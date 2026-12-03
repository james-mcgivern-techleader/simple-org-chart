package com.jm.simpleorgchart.personprofile;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldOption;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.history.*;

@Service
@Transactional(readOnly = true)
public class CustomProfileValueService {

	private final DirectorySearchRefreshService searchRefresh;
	private static final int MAX_MULTI_SELECT_OPTIONS = 50;
	private final PersonCustomFieldValueRepository values;
	private final ProfileFieldDefinitionRepository definitions;
	private final ProfileFieldOptionRepository options;
	private final PersonFieldVisibilityRepository visibility;
	private final UserRepository users;
	private final OrganisationWriteGuard writeGuard;
	private final PersonHistorySnapshotReader history;

	public CustomProfileValueService(PersonCustomFieldValueRepository values, ProfileFieldDefinitionRepository definitions,
			ProfileFieldOptionRepository options,
			PersonFieldVisibilityRepository visibility, UserRepository users, OrganisationWriteGuard writeGuard,
			DirectorySearchRefreshService searchRefresh, PersonHistorySnapshotReader history) {
		this.history=history;
		this.searchRefresh = searchRefresh;
		this.values = Objects.requireNonNull(values); this.definitions = Objects.requireNonNull(definitions);
		this.options = Objects.requireNonNull(options);
		this.visibility = Objects.requireNonNull(visibility); this.users = Objects.requireNonNull(users);
		this.writeGuard = Objects.requireNonNull(writeGuard);
	}

	@Transactional
	public List<CustomProfileValue> replaceActiveValues(OrganisationChangeContext context, UUID personId, List<CustomProfileValueCommand> commands) {
		return replace(context, personId, commands, true);
	}

	/** Complete/admin replacement allows explicit removal of otherwise archived choices. */
	@Transactional
	public List<CustomProfileValue> replaceAllValues(OrganisationChangeContext context, UUID personId, List<CustomProfileValueCommand> commands) {
		return replace(context, personId, commands, false);
	}

	@Transactional(readOnly = true)
	public List<CustomProfileValue> listAllValues(UUID personId) {
		return values.findAllByPersonIdOrderByDefinitionId(personId).stream().map(PersonCustomFieldValue::toValue).toList();
	}

	/** Explicit administrator removal; inactive values cannot be edited or introduced. */
	@Transactional
	public void removeArchivedValues(OrganisationChangeContext context, UUID personId, List<ArchivedProfileValueRemoval> removals) {
		if (removals.isEmpty()) return;
		OrganisationWrite write = writeGuard.lock(context);
		var before=history.read(personId);
		Map<UUID, PersonCustomFieldValue> stored = new HashMap<>();
		for (var value : values.findAllByPersonIdOrderByDefinitionId(personId)) stored.put(value.getDefinitionId(), value);
		Set<UUID> seen = new HashSet<>();
		for (var removal : removals) {
			if (removal == null || removal.definitionId() == null || !seen.add(removal.definitionId())) throw new IllegalArgumentException("Invalid archived removal");
			var value = stored.get(removal.definitionId());
			if (value == null) throw new IllegalArgumentException("Archived value is unavailable");
			var definition = definitions.findById(removal.definitionId()).orElseThrow();
			if (removal.optionIds() == null) {
				if (definition.isActive() && !hasOnlyArchivedSelection(value, definition)) throw new IllegalArgumentException("Only wholly archived values can be removed");
			} else {
				var ids = removal.optionIds();
				if (ids.isEmpty() || ids.stream().anyMatch(Objects::isNull) || new HashSet<>(ids).size() != ids.size()) throw new IllegalArgumentException("Invalid archived selections");
				var selected = value.getType() == CustomFieldType.MULTI_SELECT ? value.getSelectedOptionIds()
						: value.getType() == CustomFieldType.SINGLE_SELECT ? List.of(value.getSingleOptionId()) : List.<UUID>of();
				if (!selected.containsAll(ids) || (definition.isActive() && !inactiveOptionIds(definition).containsAll(ids))) throw new IllegalArgumentException("Archived selection is unavailable");
			}
		}
		for (var removal : removals) {
			var value = stored.get(removal.definitionId());
			if (removal.optionIds() == null || value.getType() == CustomFieldType.SINGLE_SELECT) values.delete(value);
			else {
				var retained = value.getSelectedOptionIds().stream().filter(id -> !removal.optionIds().contains(id)).toList();
				if (retained.isEmpty()) values.delete(value);
				else value.replaceSelections(retained, false, Set.of());
			}
		}
		values.flush(); cleanupIllegalOverrides(personId); visibility.flush(); searchRefresh.refreshPerson(personId);
		var afterSnapshot=history.read(personId);PersonHistorySnapshotReader.recordProfile(write,before,afterSnapshot,history.displayArguments(before,afterSnapshot));
	}

	private List<CustomProfileValue> replace(OrganisationChangeContext context, UUID personId, List<CustomProfileValueCommand> commands, boolean preserveArchived) {
		Objects.requireNonNull(personId, "Person ID is required");
		List<CustomProfileValueCommand> requested = commands == null ? List.of() : List.copyOf(commands);
		if (!users.existsById(personId)) throw new UserNotFoundException(personId);
		OrganisationWrite write = writeGuard.lock(context);
		var beforeSnapshot=history.read(personId);
		Map<UUID, CustomProfileValueCommand> requestedByDefinition = uniqueCommands(requested);
		Map<UUID, ProfileFieldDefinition> activeDefinitions = loadDefinitions(requestedByDefinition.keySet());
		Map<UUID, PersonCustomFieldValue> existing = new LinkedHashMap<>();
		for (PersonCustomFieldValue value : values.findAllByPersonIdOrderByDefinitionId(personId)) existing.put(value.getDefinitionId(), value);
		boolean changed = false;
		for (var entry : requestedByDefinition.entrySet()) {
			ProfileFieldDefinition definition = activeDefinitions.get(entry.getKey());
			PersonCustomFieldValue current = existing.remove(entry.getKey());
			CustomProfileValue before = current == null ? null : current.toValue();
			PersonCustomFieldValue applied = apply(personId, current, definition, entry.getValue(), preserveArchived);
			if (current == null) { values.save(applied); changed = true; }
			else if (!same(current.toValue(), before)) changed = true;
		}
		for (PersonCustomFieldValue current : existing.values()) {
			ProfileFieldDefinition definition = definitions.findById(current.getDefinitionId()).orElseThrow();
			if (!definition.isActive()) {
				if (!preserveArchived) { values.delete(current); changed = true; }
				continue;
			}
			if (preserveArchived && hasOnlyArchivedSelection(current, definition)) continue;
			if (current.getType() == CustomFieldType.MULTI_SELECT && preserveArchived) {
				Set<UUID> inactive = inactiveOptionIds(definition);
				List<UUID> before = current.getSelectedOptionIds();
				current.replaceSelections(List.of(), true, inactive);
				if (!before.equals(current.getSelectedOptionIds())) changed = true;
				if (!current.getSelectedOptionIds().isEmpty()) continue;
			}
			values.delete(current); changed = true;
		}
		values.flush();
		if (changed) {
			cleanupIllegalOverrides(personId);
			searchRefresh.refreshPerson(personId);
			visibility.flush();
			var afterSnapshot=history.read(personId);PersonHistorySnapshotReader.recordProfile(write,beforeSnapshot,afterSnapshot,history.displayArguments(beforeSnapshot,afterSnapshot));
		}
		return listAllValues(personId);
	}

	public void validateActiveValues(UUID personId, List<CustomProfileValueCommand> commands) {
		Map<UUID, CustomProfileValueCommand> requested = uniqueCommands(commands);
		Map<UUID, ProfileFieldDefinition> active = loadDefinitions(requested.keySet());
		for (var entry : requested.entrySet()) apply(personId, null, active.get(entry.getKey()), entry.getValue(), true);
	}

	private static boolean same(CustomProfileValue left, CustomProfileValue right) { return left.equals(right); }

	private Map<UUID, CustomProfileValueCommand> uniqueCommands(List<CustomProfileValueCommand> commands) {
		Map<UUID, CustomProfileValueCommand> result = new LinkedHashMap<>();
		for (CustomProfileValueCommand command : commands) {
			if (command == null || command.definitionId() == null) throw new IllegalArgumentException("Custom profile field definition ID is required");
			if (result.put(command.definitionId(), command) != null) throw new IllegalArgumentException("Custom profile values must not repeat a definition");
		}
		return result;
	}

	private Map<UUID, ProfileFieldDefinition> loadDefinitions(Set<UUID> ids) {
		Map<UUID, ProfileFieldDefinition> result = new HashMap<>();
		for (UUID id : ids) {
			ProfileFieldDefinition definition = definitions.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Profile field definition does not exist"));
			if (!definition.isActive() || definition.getOrigin() != com.jm.simpleorgchart.profilefield.ProfileFieldOrigin.CUSTOM) {
				throw new IllegalArgumentException("Custom profile field is not active");
			}
			result.put(id, definition);
		}
		return result;
	}

	private PersonCustomFieldValue apply(UUID personId, PersonCustomFieldValue current, ProfileFieldDefinition definition,
			CustomProfileValueCommand command, boolean preserveArchived) {
		CustomFieldType expected = definition.getCustomFieldType();
		if (commandType(command) != expected) throw new IllegalArgumentException("Custom profile value type does not match its definition");
		PersonCustomFieldValue target = current == null ? PersonCustomFieldValue.create(personId, definition.getId(), expected) : current;
		if (current != null && current.getType() != expected) throw new IllegalStateException("Stored custom profile value type does not match its definition");
		switch (command) {
			case CustomProfileValueCommand.ShortText text -> target.setScalar(expected, plain(text.value(), 200, "Short text"));
			case CustomProfileValueCommand.LongText text -> target.setScalar(expected, plain(text.value(), 2000, "Long text"));
			case CustomProfileValueCommand.Decimal decimal -> target.setScalar(expected, decimal(decimal.value()));
			case CustomProfileValueCommand.BooleanValue bool -> target.setScalar(expected, bool.value());
			case CustomProfileValueCommand.CalendarDate date -> target.setScalar(expected, Objects.requireNonNull(date.value(), "Calendar date is required"));
			case CustomProfileValueCommand.HttpsUrl url -> target.setScalar(expected, httpsUrl(url.value()));
			case CustomProfileValueCommand.Email email -> target.setScalar(expected, email(email.value()));
			case CustomProfileValueCommand.Phone phone -> target.setScalar(expected, phone(phone.value()));
			case CustomProfileValueCommand.SingleSelect single -> {
				UUID optionId = requireActiveOption(definition, single.optionId()); target.setSingleOption(optionId);
			}
			case CustomProfileValueCommand.MultiSelect multi -> {
				if (multi.optionIds().size() > MAX_MULTI_SELECT_OPTIONS) throw new IllegalArgumentException("Multi-select values must contain at most 50 options");
				Set<UUID> selected = new HashSet<>();
				for (UUID optionId : multi.optionIds()) { if (!selected.add(optionId)) throw new IllegalArgumentException("Multi-select options must not repeat"); requireActiveOption(definition, optionId); }
				Set<UUID> inactive = inactiveOptionIds(definition);
				if (preserveArchived && current != null) {
					Set<UUID> retained = new HashSet<>(selected);
					current.getSelectedOptionIds().stream().filter(inactive::contains).forEach(retained::add);
					if (retained.size() > MAX_MULTI_SELECT_OPTIONS) {
						throw new IllegalArgumentException("Multi-select values must contain at most 50 options including archived selections");
					}
				}
				target.replaceSelections(multi.optionIds(), preserveArchived, inactive);
			}
		}
		return target;
	}

	private boolean hasOnlyArchivedSelection(PersonCustomFieldValue value, ProfileFieldDefinition definition) {
		if (value.getType() == CustomFieldType.SINGLE_SELECT) return inactiveOptionIds(definition).contains(value.getSingleOptionId());
		return false;
	}
	private Set<UUID> inactiveOptionIds(ProfileFieldDefinition definition) {
		return optionList(definition).stream()
				.filter(option -> !option.isActive()).map(ProfileFieldOption::getId).collect(java.util.stream.Collectors.toSet());
	}
	private List<ProfileFieldOption> optionList(ProfileFieldDefinition definition) {
		return options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definition.getId());
	}
	private UUID requireActiveOption(ProfileFieldDefinition definition, UUID id) {
		if (id == null) throw new IllegalArgumentException("Profile field option ID is required");
		ProfileFieldOption option = options.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile field option does not exist"));
		if (!option.getDefinitionId().equals(definition.getId())) throw new IllegalArgumentException("Profile field option does not belong to its definition");
		if (!option.isActive()) throw new IllegalArgumentException("Profile field option is not active");
		return id;
	}
	private void cleanupIllegalOverrides(UUID personId) {
		Map<UUID, PersonCustomFieldValue> current = new HashMap<>();
		for (PersonCustomFieldValue value : values.findAllByPersonIdOrderByDefinitionId(personId)) current.put(value.getDefinitionId(), value);
		for (PersonFieldVisibility hidden : visibility.findAllByPersonId(personId)) {
			PersonCustomFieldValue value = current.get(hidden.getFieldDefinitionId());
			if (value == null) {
				var definition=definitions.findById(hidden.getFieldDefinitionId()).orElseThrow();
				if(definition.getOrigin()==com.jm.simpleorgchart.profilefield.ProfileFieldOrigin.CUSTOM) visibility.deleteByPersonIdAndFieldDefinitionId(personId,definition.getId());
				continue;
			}
			ProfileFieldDefinition definition = definitions.findById(value.getDefinitionId()).orElseThrow();
			if (!definition.isActive() || !definition.isUserHideable() || !hasActiveVisibleValue(value, definition)) {
				visibility.deleteByPersonIdAndFieldDefinitionId(personId, definition.getId());
			}
		}
	}
	private boolean hasActiveVisibleValue(PersonCustomFieldValue value, ProfileFieldDefinition definition) {
		if (value.getType() == CustomFieldType.SINGLE_SELECT) return !inactiveOptionIds(definition).contains(value.getSingleOptionId());
		if (value.getType() == CustomFieldType.MULTI_SELECT) return value.getSelectedOptionIds().stream().anyMatch(id -> !inactiveOptionIds(definition).contains(id));
		return true;
	}
	private static CustomFieldType commandType(CustomProfileValueCommand command) { return switch (command) {
		case CustomProfileValueCommand.ShortText ignored -> CustomFieldType.SHORT_TEXT; case CustomProfileValueCommand.LongText ignored -> CustomFieldType.LONG_TEXT;
		case CustomProfileValueCommand.Decimal ignored -> CustomFieldType.DECIMAL; case CustomProfileValueCommand.BooleanValue ignored -> CustomFieldType.BOOLEAN;
		case CustomProfileValueCommand.CalendarDate ignored -> CustomFieldType.DATE; case CustomProfileValueCommand.HttpsUrl ignored -> CustomFieldType.HTTPS_URL;
		case CustomProfileValueCommand.Email ignored -> CustomFieldType.EMAIL; case CustomProfileValueCommand.Phone ignored -> CustomFieldType.PHONE;
		case CustomProfileValueCommand.SingleSelect ignored -> CustomFieldType.SINGLE_SELECT; case CustomProfileValueCommand.MultiSelect ignored -> CustomFieldType.MULTI_SELECT; }; }
	private static String plain(String value, int max, String label) { String normalized = value == null ? null : value.strip();
		if (normalized == null || normalized.isEmpty()) throw new IllegalArgumentException(label + " is required");
		if (normalized.codePointCount(0, normalized.length()) > max) throw new IllegalArgumentException(label + " exceeds " + max + " characters"); return normalized; }
	private static BigDecimal decimal(String value) { String normalized = plain(value, 41, "Decimal");
		if (normalized.contains("e") || normalized.contains("E") || !normalized.matches("[+-]?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?")) throw new IllegalArgumentException("Decimal must be a plain canonical decimal string");
		BigDecimal parsed = new BigDecimal(normalized); if (parsed.scale() > 10 || parsed.precision() > 30
				|| parsed.precision() - parsed.scale() > 20 || !parsed.toPlainString().equals(normalized)) {
			throw new IllegalArgumentException("Decimal must be canonical NUMERIC(30,10)");
		} return parsed.setScale(10); }
	private static String httpsUrl(String value) { String normalized = plain(value, 2000, "HTTPS URL"); try { URI uri = URI.create(normalized); if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) throw new IllegalArgumentException(); return normalized; } catch (IllegalArgumentException ex) { throw new IllegalArgumentException("URL must be an absolute HTTPS URL"); } }
	private static String email(String value) { String normalized = plain(value, 320, "Email"); if (!normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw new IllegalArgumentException("Email must be valid"); return normalized; }
	private static String phone(String value) { String normalized = plain(value, 50, "Phone"); String digits = normalized.replaceAll("\\D", ""); boolean grammar = normalized.matches("(?i)^\\+?[0-9(). -]*(?:(?:ext\\.?|x)[ .-]*[0-9(). -]+)?$"); if (!grammar || digits.length() < 3 || digits.length() > 30) throw new IllegalArgumentException("Phone must contain between 3 and 30 digits and use safe dialling characters"); return normalized; }
}

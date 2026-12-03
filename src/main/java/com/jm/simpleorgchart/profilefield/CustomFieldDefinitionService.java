package com.jm.simpleorgchart.profilefield;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.personprofile.PersonCustomFieldValue;
import com.jm.simpleorgchart.personprofile.PersonCustomFieldValueRepository;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.history.*;

@Service
@Transactional(readOnly = true)
public class CustomFieldDefinitionService {

	private final DirectorySearchRefreshService searchRefresh;
	private static final int MAX_ACTIVE_FIELDS = 100;
	private static final int MAX_ACTIVE_OPTIONS = 100;
	private final ProfileFieldDefinitionRepository definitions;
	private final ProfileFieldOptionRepository options;
	private final PersonCustomFieldValueRepository values;
	private final PersonFieldVisibilityRepository visibility;
	private final OrganisationWriteGuard writeGuard;
	private final ProfileFieldHistoryRecorder history;

	public CustomFieldDefinitionService(ProfileFieldDefinitionRepository definitions, ProfileFieldOptionRepository options,
			PersonCustomFieldValueRepository values, PersonFieldVisibilityRepository visibility, OrganisationWriteGuard writeGuard,
			DirectorySearchRefreshService searchRefresh, ProfileFieldHistoryRecorder history) {
		this.history=history;
		this.searchRefresh = searchRefresh;
		this.definitions = Objects.requireNonNull(definitions); this.options = Objects.requireNonNull(options);
		this.values = Objects.requireNonNull(values); this.visibility = Objects.requireNonNull(visibility);
		this.writeGuard = Objects.requireNonNull(writeGuard);
	}

	@Transactional
	public ProfileFieldDefinition create(OrganisationChangeContext context, CustomFieldDefinitionCommand command) {
		Objects.requireNonNull(command, "Custom field definition command is required");
		if (!command.active()) throw new IllegalArgumentException("New custom profile fields must start active");
		validateOptions(command.type(), command.options());
		OrganisationWrite write = writeGuard.lock(context);
		if (definitions.countByOriginAndActive(ProfileFieldOrigin.CUSTOM, true) >= MAX_ACTIVE_FIELDS) {
			throw new IllegalStateException("At most 100 active custom profile fields are allowed");
		}
		ProfileFieldDefinition definition = ProfileFieldDefinition.custom(command.stableKey(), command.label(), command.type(), command.userHideable());
		definition.replaceCustomPresentation(command.stableKey(), command.type(), command.label(), command.helpText(),
				command.displaySection(), command.displayOrder(), true, command.userHideable());
		definition=definitions.save(definition);
		for (CustomFieldDefinitionCommand.Option option : command.options()) options.save(ProfileFieldOption.create(definition,
				option.label(), option.displayOrder(), option.active()));
		options.flush();
		history.created(write,definition);
		return definition;
	}

	@Transactional
	public ProfileFieldDefinition replace(OrganisationChangeContext context, UUID definitionId, CustomFieldDefinitionCommand command, long expectedVersion) {
		Objects.requireNonNull(command, "Custom field definition command is required");
		OrganisationWrite write = writeGuard.lock(context);
		ProfileFieldDefinition definition = requireCustom(definitionId);
		var before=history.read(definition);
		checkVersion(definition, expectedVersion);
		validateOptions(command.type(), command.options());
		if (!definition.isActive() && command.active()
				&& definitions.countByOriginAndActive(ProfileFieldOrigin.CUSTOM, true) >= MAX_ACTIVE_FIELDS) {
			throw new IllegalStateException("At most 100 active custom profile fields are allowed");
		}
		boolean metadataChanged = metadataChanged(definition, command);
		definition.replaceCustomPresentation(command.stableKey(), command.type(), command.label(), command.helpText(),
				command.displaySection(), command.displayOrder(), command.active(), command.userHideable());
		List<ProfileFieldOption> existing = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definitionId);
		boolean optionsChanged = replaceOptions(definition, existing, command.options());
		boolean changed = metadataChanged || optionsChanged;
		if (!changed) return definition;
		if (optionsChanged) definition.touchOptions();
		definitions.saveAndFlush(definition);
		options.flush();
		if (!definition.isActive() || !definition.isUserHideable()) visibility.deleteByFieldDefinitionId(definitionId);
		cleanupRetiredOptionOverrides(definition, existing);
		searchRefresh.refreshDefinition(definitionId);
		visibility.flush();history.replaced(write,before,definition);
		return definition;
	}

	@Transactional
	public ProfileFieldDefinition activate(OrganisationChangeContext context, UUID definitionId, long expectedVersion) {
		writeGuard.lock(context);
		ProfileFieldDefinition definition = requireCustom(definitionId); checkVersion(definition, expectedVersion);
		if (definition.isActive()) return definition;
		return replace(context, definitionId, new CustomFieldDefinitionCommand(definition.getStableKey(), definition.getCustomFieldType(),
				definition.getLabel(), definition.getHelpText(), definition.getDisplaySection(), definition.getDisplayOrder(), true,
				definition.isUserHideable(), optionCommands(definitionId)), expectedVersion);
	}

	@Transactional
	public ProfileFieldDefinition deactivate(OrganisationChangeContext context, UUID definitionId, long expectedVersion) {
		writeGuard.lock(context);
		ProfileFieldDefinition definition = requireCustom(definitionId); checkVersion(definition, expectedVersion);
		if (!definition.isActive()) return definition;
		return replace(context, definitionId, new CustomFieldDefinitionCommand(definition.getStableKey(), definition.getCustomFieldType(),
				definition.getLabel(), definition.getHelpText(), definition.getDisplaySection(), definition.getDisplayOrder(), false,
				definition.isUserHideable(), optionCommands(definitionId)), expectedVersion);
	}

	@Transactional
	public void delete(OrganisationChangeContext context, UUID definitionId, long expectedVersion) {
		OrganisationWrite write = writeGuard.lock(context);
		ProfileFieldDefinition definition = requireCustom(definitionId); checkVersion(definition, expectedVersion);
		if (values.existsByDefinitionId(definitionId) || visibility.existsByFieldDefinitionId(definitionId)) {
			throw new IllegalStateException("Custom profile field definitions with values or privacy overrides must be deactivated");
		}
		var before=history.read(definition);
		options.deleteAll(options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definitionId));
		definitions.delete(definition); definitions.flush(); history.deleted(write,before);
	}

	private boolean replaceOptions(ProfileFieldDefinition definition, List<ProfileFieldOption> existing,
			List<CustomFieldDefinitionCommand.Option> requested) {
		Map<UUID, ProfileFieldOption> existingById = new HashMap<>();
		for (ProfileFieldOption option : existing) existingById.put(option.getId(), option);
		Set<UUID> requestedIds = new HashSet<>(); boolean changed = false;
		for (CustomFieldDefinitionCommand.Option command : requested) {
			if (command.id() == null) { options.save(ProfileFieldOption.create(definition, command.label(), command.displayOrder(), command.active())); changed = true; continue; }
			if (!requestedIds.add(command.id())) throw new IllegalArgumentException("Profile field option IDs must not repeat");
			ProfileFieldOption option = existingById.remove(command.id());
			if (option == null) throw new IllegalArgumentException("Profile field option does not belong to this definition");
			if (!same(option, command)) { option.update(command.label(), command.displayOrder(), command.active()); changed = true; }
		}
		for (ProfileFieldOption absent : existingById.values()) {
			if (values.findAllUsingOption(absent.getId()).isEmpty()) { options.delete(absent); }
			else if (absent.isActive()) { absent.update(absent.getLabel(), absent.getDisplayOrder(), false); }
			else continue;
			changed = true;
		}
		long active = requested.stream().filter(CustomFieldDefinitionCommand.Option::active).count();
		for (ProfileFieldOption absent : existingById.values()) if (!values.findAllUsingOption(absent.getId()).isEmpty() && absent.isActive()) active++;
		if (active > MAX_ACTIVE_OPTIONS) throw new IllegalArgumentException("Select fields must contain at most 100 active options");
		return changed;
	}

	private void cleanupRetiredOptionOverrides(ProfileFieldDefinition definition, List<ProfileFieldOption> before) {
		if (definition.getCustomFieldType() != CustomFieldType.SINGLE_SELECT && definition.getCustomFieldType() != CustomFieldType.MULTI_SELECT) return;
		Set<UUID> active = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definition.getId()).stream()
				.filter(ProfileFieldOption::isActive).map(ProfileFieldOption::getId).collect(java.util.stream.Collectors.toSet());
		for (PersonCustomFieldValue value : values.findAllByDefinitionId(definition.getId())) {
			boolean visible = switch (value.getType()) {
				case SINGLE_SELECT -> active.contains(value.getSingleOptionId());
				case MULTI_SELECT -> value.getSelectedOptionIds().stream().anyMatch(active::contains);
				default -> true;
			};
			if (!visible) visibility.deleteByPersonIdAndFieldDefinitionId(value.getPersonId(), definition.getId());
		}
	}

	private static boolean metadataChanged(ProfileFieldDefinition definition, CustomFieldDefinitionCommand command) {
		return !definition.getStableKey().equals(command.stableKey()) || definition.getCustomFieldType() != command.type()
				|| !definition.getLabel().equals(command.label() == null ? null : command.label().strip())
				|| !Objects.equals(definition.getHelpText(), normalized(command.helpText()))
				|| !definition.getDisplaySection().equals(command.displaySection() == null ? null : command.displaySection().strip())
				|| definition.getDisplayOrder() != command.displayOrder() || definition.isActive() != command.active()
				|| definition.isUserHideable() != command.userHideable();
	}
	private static String normalized(String value) { if (value == null) return null; String result = value.strip(); return result.isEmpty() ? null : result; }
	private static boolean same(ProfileFieldOption option, CustomFieldDefinitionCommand.Option command) {
		return option.getLabel().equals(command.label() == null ? null : command.label().strip())
				&& option.getDisplayOrder() == command.displayOrder() && option.isActive() == command.active();
	}
	private static void validateOptions(CustomFieldType type, List<CustomFieldDefinitionCommand.Option> options) {
		if (type == null) throw new IllegalArgumentException("Custom field type is required");
		if ((type == CustomFieldType.SINGLE_SELECT || type == CustomFieldType.MULTI_SELECT)) {
			if (options.stream().filter(CustomFieldDefinitionCommand.Option::active).count() > MAX_ACTIVE_OPTIONS) throw new IllegalArgumentException("Select fields must contain at most 100 active options");
		} else if (!options.isEmpty()) throw new IllegalArgumentException("Only select custom fields may have options");
	}
	private List<CustomFieldDefinitionCommand.Option> optionCommands(UUID id) {
		return options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(id).stream()
				.map(option -> new CustomFieldDefinitionCommand.Option(option.getId(), option.getLabel(), option.getDisplayOrder(), option.isActive())).toList();
	}
	private ProfileFieldDefinition requireCustom(UUID id) {
		ProfileFieldDefinition definition = definitions.findById(Objects.requireNonNull(id, "Profile field definition ID is required"))
				.orElseThrow(() -> new IllegalArgumentException("Profile field definition does not exist"));
		if (definition.getOrigin() != ProfileFieldOrigin.CUSTOM) throw new IllegalArgumentException("Only custom definitions may be changed");
		return definition;
	}
	private static void checkVersion(ProfileFieldDefinition definition, long expectedVersion) {
		if (definition.getVersion() != expectedVersion) throw new IllegalStateException("Profile field definition version does not match");
	}
}

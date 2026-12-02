package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldDefinition;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption;
import com.jm.simpleorgchart.history.OrganisationHistoryState.HiddenField;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;

/** Global field catalogue transitions plus the affected per-person field projections. */
public sealed interface ProfileFieldHistoryEvent extends OrganisationHistoryEvent permits ProfileFieldHistoryEvent.DefinitionCreated,
		ProfileFieldHistoryEvent.DefinitionReplaced, ProfileFieldHistoryEvent.DefinitionActivationChanged, ProfileFieldHistoryEvent.DefinitionDeleted,
		ProfileFieldHistoryEvent.OptionCreated, ProfileFieldHistoryEvent.OptionReplaced, ProfileFieldHistoryEvent.OptionsReordered,
		ProfileFieldHistoryEvent.OptionActivationChanged, ProfileFieldHistoryEvent.OptionDeleted {

	record PersonFieldState(UUID personId, List<CustomProfileValue> customValues, List<HiddenField> hiddenFields) {
		public PersonFieldState {
			Objects.requireNonNull(personId, "Person ID is required");
			customValues = canonical(customValues, CustomProfileValue::definitionId);
			hiddenFields = canonical(hiddenFields, HiddenField::definitionId);
		}
	}
	FieldDefinition previous();
	FieldDefinition current();
	List<PersonFieldState> previousPeople();
	List<PersonFieldState> currentPeople();
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() {
		FieldDefinition snapshot = current() == null ? previous() : current();
		return new HistorySubject("profile-field", snapshot.id(), snapshot.label());
	}

	record DefinitionCreated(FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public DefinitionCreated { require(current, "Current definition"); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); displayArguments = arguments(displayArguments); }
		@Override public FieldDefinition previous() { return null; }
		@Override public String stableType() { return "profile-field.created"; }
		@Override public DefinitionDeleted inverse() { return new DefinitionDeleted(current, currentPeople, previousPeople, displayArguments); }
	}
	record DefinitionReplaced(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public DefinitionReplaced { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.replaced"; }
		@Override public DefinitionReplaced inverse() { return new DefinitionReplaced(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record DefinitionActivationChanged(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public DefinitionActivationChanged { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); if (!sameDefinitionExceptOptions(previous, current) || !previous.options().equals(current.options()) || previous.active() == current.active()) throw new IllegalArgumentException("Definition activation must be the only change"); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.activation-changed"; }
		@Override public DefinitionActivationChanged inverse() { return new DefinitionActivationChanged(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record DefinitionDeleted(FieldDefinition previous, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public DefinitionDeleted { require(previous, "Previous definition"); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); displayArguments = arguments(displayArguments); }
		@Override public FieldDefinition current() { return null; }
		@Override public String stableType() { return "profile-field.deleted"; }
		@Override public DefinitionCreated inverse() { return new DefinitionCreated(previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionCreated(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionCreated { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); validateOptions(previous, current, 1, option -> option.equals(find(current, option.id()))); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-created"; }
		@Override public OptionDeleted inverse() { return new OptionDeleted(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionReplaced(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionReplaced { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); validateOptions(previous, current, 0, option -> option.displayOrder() == find(current, option.id()).displayOrder()); requireExactly(previous, current, option -> !option.equals(find(current, option.id())), 1); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-replaced"; }
		@Override public OptionReplaced inverse() { return new OptionReplaced(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionsReordered(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionsReordered { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); validateOptions(previous, current, 0, option -> option.label().equals(find(current, option.id()).label()) && option.active() == find(current, option.id()).active()); requireExactly(previous, current, option -> option.displayOrder() != find(current, option.id()).displayOrder(), 1, Integer.MAX_VALUE); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.options-reordered"; }
		@Override public OptionsReordered inverse() { return new OptionsReordered(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionActivationChanged(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionActivationChanged { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); validateOptions(previous, current, 0, option -> option.label().equals(find(current, option.id()).label()) && option.displayOrder() == find(current, option.id()).displayOrder()); requireExactly(previous, current, option -> option.active() != find(current, option.id()).active(), 1); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-activation-changed"; }
		@Override public OptionActivationChanged inverse() { return new OptionActivationChanged(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionDeleted(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionDeleted { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); validateOptions(previous, current, -1, option -> option.equals(find(current, option.id()))); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-deleted"; }
		@Override public OptionCreated inverse() { return new OptionCreated(current, previous, currentPeople, previousPeople, displayArguments); }
	}

	private static void validateDefinition(FieldDefinition previous, FieldDefinition current) {
		require(previous, "Previous definition"); require(current, "Current definition");
		if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Definition identity must not change");
	}
	private static void validatePeople(List<PersonFieldState> previous, List<PersonFieldState> current) {
		if (!previous.stream().map(PersonFieldState::personId).toList().equals(current.stream().map(PersonFieldState::personId).toList())) throw new IllegalArgumentException("Affected people must not change");
	}
	private static boolean sameDefinitionExceptOptions(FieldDefinition previous, FieldDefinition current) { return new FieldDefinition(previous.id(), previous.stableKey(), previous.origin(), previous.systemFieldShape(), previous.customFieldType(), previous.label(), previous.helpText(), previous.displaySection(), previous.displayOrder(), current.active(), previous.userHideable(), previous.keyLocked(), previous.typeLocked(), previous.hideabilityLocked(), previous.deletionLocked(), current.options()).equals(current); }
	private static void validateOptions(FieldDefinition previous, FieldDefinition current, int delta, Predicate<FieldOption> retainedOptionAllowed) {
		if (!sameDefinitionExceptOptions(previous, current) || previous.active() != current.active()
				|| current.options().size() - previous.options().size() != delta) {
			throw new IllegalArgumentException("Event option delta is invalid");
		}
		List<UUID> previousIds = previous.options().stream().map(FieldOption::id).toList();
		List<UUID> currentIds = current.options().stream().map(FieldOption::id).toList();
		if (delta >= 0 && !currentIds.containsAll(previousIds) || delta <= 0 && !previousIds.containsAll(currentIds)) {
			throw new IllegalArgumentException("Event must preserve retained option identities");
		}
		if (previous.options().stream().filter(option -> currentIds.contains(option.id())).anyMatch(option -> !retainedOptionAllowed.test(option))) {
			throw new IllegalArgumentException("Event includes unrelated option changes");
		}
	}
	private static FieldOption find(FieldDefinition definition, UUID id) {
		return definition.options().stream().filter(option -> option.id().equals(id)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Option identity must not change"));
	}
	private static void requireExactly(FieldDefinition previous, FieldDefinition current, Predicate<com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption> changed, int count) { requireExactly(previous,current,changed,count,count); }
	private static void requireExactly(FieldDefinition previous, FieldDefinition current, Predicate<com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption> changed, int min, int max) { long count=previous.options().stream().filter(changed).count(); if(count<min||count>max) throw new IllegalArgumentException("Event option delta is invalid"); }
	private static <T> List<T> canonical(List<T> values, java.util.function.Function<T, UUID> id) {
		Objects.requireNonNull(values, "Collection is required");
		List<T> copy = List.copyOf(values).stream().sorted(Comparator.comparing(id)).toList();
		if (copy.stream().map(id).distinct().count() != copy.size()) throw new IllegalArgumentException("Duplicate ID");
		return copy;
	}
	private static <T> T require(T value, String label) { return Objects.requireNonNull(value, label + " is required"); }
	private static Map<String, String> arguments(Map<String, String> values) { return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values))); }
}

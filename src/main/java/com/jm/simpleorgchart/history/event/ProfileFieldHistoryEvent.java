package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldDefinition;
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
		public DefinitionActivationChanged { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); if (previous.active() == current.active()) throw new IllegalArgumentException("Definition activation must change"); displayArguments = arguments(displayArguments); }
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
		public OptionCreated { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); requireOptionCount(previous, current, 1); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-created"; }
		@Override public OptionDeleted inverse() { return new OptionDeleted(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionReplaced(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionReplaced { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); requireOptionCount(previous, current, 0); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-replaced"; }
		@Override public OptionReplaced inverse() { return new OptionReplaced(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionsReordered(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionsReordered { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); requireOptionCount(previous, current, 0); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.options-reordered"; }
		@Override public OptionsReordered inverse() { return new OptionsReordered(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionActivationChanged(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionActivationChanged { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); requireOptionCount(previous, current, 0); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile-field.option-activation-changed"; }
		@Override public OptionActivationChanged inverse() { return new OptionActivationChanged(current, previous, currentPeople, previousPeople, displayArguments); }
	}
	record OptionDeleted(FieldDefinition previous, FieldDefinition current, List<PersonFieldState> previousPeople, List<PersonFieldState> currentPeople, Map<String, String> displayArguments) implements ProfileFieldHistoryEvent {
		public OptionDeleted { validateDefinition(previous, current); previousPeople = canonical(previousPeople, PersonFieldState::personId); currentPeople = canonical(currentPeople, PersonFieldState::personId); validatePeople(previousPeople, currentPeople); requireOptionCount(previous, current, -1); displayArguments = arguments(displayArguments); }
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
	private static void requireOptionCount(FieldDefinition previous, FieldDefinition current, int delta) {
		if (current.options().size() - previous.options().size() != delta) throw new IllegalArgumentException("Event option delta is invalid");
	}
	private static <T> List<T> canonical(List<T> values, java.util.function.Function<T, UUID> id) {
		Objects.requireNonNull(values, "Collection is required");
		List<T> copy = List.copyOf(values).stream().sorted(Comparator.comparing(id)).toList();
		if (copy.stream().map(id).distinct().count() != copy.size()) throw new IllegalArgumentException("Duplicate ID");
		return copy;
	}
	private static <T> T require(T value, String label) { return Objects.requireNonNull(value, label + " is required"); }
	private static Map<String, String> arguments(Map<String, String> values) { return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values))); }
}

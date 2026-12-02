package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;

/** Person-owned standard profile, custom-value and visibility transitions. */
public sealed interface ProfileHistoryEvent extends OrganisationHistoryEvent
		permits ProfileHistoryEvent.StandardReplaced, ProfileHistoryEvent.CustomValuesChanged, ProfileHistoryEvent.FieldVisibilityChanged {

	Person previous();
	Person current();
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() { return new HistorySubject("person", current().id(), current().fullName()); }

	record StandardReplaced(Person previous, Person current, Map<String, String> displayArguments) implements ProfileHistoryEvent {
		public StandardReplaced { validate(previous, current, Change.STANDARD); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.standard-replaced"; }
		@Override public StandardReplaced inverse() { return new StandardReplaced(current, previous, displayArguments); }
	}
	record CustomValuesChanged(Person previous, Person current, Map<String, String> displayArguments) implements ProfileHistoryEvent {
		public CustomValuesChanged { validate(previous, current, Change.CUSTOM_VALUES); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.custom-values-changed"; }
		@Override public CustomValuesChanged inverse() { return new CustomValuesChanged(current, previous, displayArguments); }
	}
	record FieldVisibilityChanged(Person previous, Person current, Map<String, String> displayArguments) implements ProfileHistoryEvent {
		public FieldVisibilityChanged { validate(previous, current, Change.VISIBILITY); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.field-visibility-changed"; }
		@Override public FieldVisibilityChanged inverse() { return new FieldVisibilityChanged(current, previous, displayArguments); }
	}

	enum Change { STANDARD, CUSTOM_VALUES, VISIBILITY }
	private static void validate(Person previous, Person current, Change change) {
		Objects.requireNonNull(previous, "Previous snapshot is required");
		Objects.requireNonNull(current, "Current snapshot is required");
		if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
		Person expected = switch (change) {
			case STANDARD -> new Person(previous.id(), previous.fullName(), previous.email(), previous.positionId(), previous.supplierName(), previous.roles(), previous.onboardingState(), current.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
			case CUSTOM_VALUES -> new Person(previous.id(), previous.fullName(), previous.email(), previous.positionId(), previous.supplierName(), previous.roles(), previous.onboardingState(), previous.profile(), current.customValues(), previous.hiddenFields(), previous.photo());
			case VISIBILITY -> new Person(previous.id(), previous.fullName(), previous.email(), previous.positionId(), previous.supplierName(), previous.roles(), previous.onboardingState(), previous.profile(), previous.customValues(), current.hiddenFields(), previous.photo());
		};
		if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated person fields");
	}
	private static Map<String, String> arguments(Map<String, String> values) {
		return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values)));
	}
}

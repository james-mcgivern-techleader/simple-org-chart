package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;

public sealed interface PersonHistoryEvent extends OrganisationHistoryEvent
		permits PersonHistoryEvent.Created, PersonHistoryEvent.DetailsChanged,
		PersonHistoryEvent.RolesChanged, PersonHistoryEvent.PositionChanged, PersonHistoryEvent.OnboardingChanged, PersonHistoryEvent.Deleted {

	default Person previous() { return null; }
	default Person current() { return null; }
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() {
		Person snapshot = current() == null ? previous() : current();
		return new HistorySubject("person", snapshot.id(), snapshot.fullName());
	}

	record Created(Person current, Map<String, String> displayArguments) implements PersonHistoryEvent {
		public Created {
			Objects.requireNonNull(current, "Current snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "person.created"; }
		@Override public PersonHistoryEvent inverse() { return new Deleted(current, displayArguments); }
	}

	record DetailsChanged(Person previous, Person current, Map<String, String> displayArguments) implements PersonHistoryEvent {
		public DetailsChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Person expected = new Person(previous.id(), current.fullName(), current.email(), previous.positionId(),
					current.supplierName(), previous.roles(), previous.onboardingState(),
					previous.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated person fields");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "person.details-changed"; }
		@Override public PersonHistoryEvent inverse() { return new DetailsChanged(current, previous, displayArguments); }
	}

	record RolesChanged(Person previous, Person current, Map<String, String> displayArguments) implements PersonHistoryEvent {
		public RolesChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Person expected = new Person(previous.id(), previous.fullName(), previous.email(), previous.positionId(),
					previous.supplierName(), current.roles(), previous.onboardingState(),
					previous.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated person fields");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "person.roles-changed"; }
		@Override public PersonHistoryEvent inverse() { return new RolesChanged(current, previous, displayArguments); }
	}

	record PositionChanged(Person previous, Person current, Map<String, String> displayArguments) implements PersonHistoryEvent {
		public PositionChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Person expected = new Person(previous.id(), previous.fullName(), previous.email(), current.positionId(),
					previous.supplierName(), previous.roles(), previous.onboardingState(),
					previous.profile(), previous.customValues(), previous.hiddenFields(), previous.photo());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated person fields");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "person.position-changed"; }
		@Override public PersonHistoryEvent inverse() {
			Map<String, String> inverse = new TreeMap<>(displayArguments);
			String previousLabel = inverse.remove("previousReferenceDisplayName");
			String currentLabel = inverse.remove("currentReferenceDisplayName");
			if (currentLabel != null) inverse.put("previousReferenceDisplayName", currentLabel);
			if (previousLabel != null) inverse.put("currentReferenceDisplayName", previousLabel);
			return new PositionChanged(current, previous, inverse);
		}
	}

	record OnboardingChanged(Person previous, Person current, Map<String,String> displayArguments) implements PersonHistoryEvent {
		public OnboardingChanged {
			Objects.requireNonNull(previous);Objects.requireNonNull(current);
			Person expected=new Person(previous.id(),previous.fullName(),previous.email(),previous.positionId(),previous.supplierName(),previous.roles(),current.onboardingState(),previous.profile(),previous.customValues(),previous.hiddenFields(),previous.photo());
			if(!expected.equals(current) || previous.onboardingState()==current.onboardingState())throw new IllegalArgumentException("Onboarding must be the only change");
			displayArguments=arguments(displayArguments);
		}
		@Override public String stableType(){return "person.onboarding-changed";}
		@Override public OnboardingChanged inverse(){return new OnboardingChanged(current,previous,displayArguments);}
	}

	record Deleted(Person previous, Map<String, String> displayArguments) implements PersonHistoryEvent {
		public Deleted {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "person.deleted"; }
		@Override public PersonHistoryEvent inverse() { return new Created(previous, displayArguments); }
	}

	private static Map<String, String> arguments(Map<String, String> values) {
		Map<String, String> copy = new TreeMap<>(Map.copyOf(values));
		return Collections.unmodifiableMap(copy);
	}
}

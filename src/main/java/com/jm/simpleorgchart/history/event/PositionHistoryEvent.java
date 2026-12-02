package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Position;

/**
 * Relationship changes capture both reference labels alongside their typed snapshot IDs.
 * An absent manager/team has an explicit empty label; present references require nonblank labels.
 */
public sealed interface PositionHistoryEvent extends OrganisationHistoryEvent
		permits PositionHistoryEvent.Created, PositionHistoryEvent.ManagerChanged,
		PositionHistoryEvent.TeamChanged, PositionHistoryEvent.JobRoleChanged, PositionHistoryEvent.Deleted {

	String PREVIOUS_REFERENCE_DISPLAY_NAME = "previousReferenceDisplayName";
	String CURRENT_REFERENCE_DISPLAY_NAME = "currentReferenceDisplayName";

	default Position previous() { return null; }
	default Position current() { return null; }
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() {
		Position snapshot = current() == null ? previous() : current();
		return new HistorySubject("position", snapshot.id(), displayArguments().get("displayName"));
	}

	record Created(Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public Created {
			Objects.requireNonNull(current, "Current snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.created"; }
		@Override public PositionHistoryEvent inverse() { return new Deleted(current, displayArguments); }
	}

	record ManagerChanged(Position previous, Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public ManagerChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Position expected = new Position(previous.id(), current.managerPositionId(), previous.teamId(), previous.jobRoleId());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated position fields");
			displayArguments = relationshipArguments(displayArguments, previous.managerPositionId(), current.managerPositionId());
		}
		@Override public String stableType() { return "position.manager-changed"; }
		@Override public PositionHistoryEvent inverse() { return new ManagerChanged(current, previous, inverseArguments(displayArguments)); }
	}

	record TeamChanged(Position previous, Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public TeamChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Position expected = new Position(previous.id(), previous.managerPositionId(), current.teamId(), previous.jobRoleId());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated position fields");
			displayArguments = relationshipArguments(displayArguments, previous.teamId(), current.teamId());
		}
		@Override public String stableType() { return "position.team-changed"; }
		@Override public PositionHistoryEvent inverse() { return new TeamChanged(current, previous, inverseArguments(displayArguments)); }
	}

	record JobRoleChanged(Position previous, Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public JobRoleChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Position expected = new Position(previous.id(), previous.managerPositionId(), previous.teamId(), current.jobRoleId());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated position fields");
			displayArguments = relationshipArguments(displayArguments, previous.jobRoleId(), current.jobRoleId());
		}
		@Override public String stableType() { return "position.job-role-changed"; }
		@Override public PositionHistoryEvent inverse() { return new JobRoleChanged(current, previous, inverseArguments(displayArguments)); }
	}

	record Deleted(Position previous, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public Deleted {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.deleted"; }
		@Override public PositionHistoryEvent inverse() { return new Created(previous, displayArguments); }
	}

	private static Map<String, String> relationshipArguments(Map<String, String> values, UUID previousId, UUID currentId) {
		Map<String, String> copy = arguments(values);
		validateReferenceLabel(copy.get(PREVIOUS_REFERENCE_DISPLAY_NAME), previousId);
		validateReferenceLabel(copy.get(CURRENT_REFERENCE_DISPLAY_NAME), currentId);
		return copy;
	}

	private static void validateReferenceLabel(String label, UUID referenceId) {
		if (label == null || (referenceId == null ? !label.isEmpty() : label.isBlank())) {
			throw new IllegalArgumentException("Reference labels must be captured: empty for absent references, nonblank for present references");
		}
	}

	private static Map<String, String> inverseArguments(Map<String, String> values) {
		Map<String, String> inverse = new TreeMap<>(values);
		inverse.put(PREVIOUS_REFERENCE_DISPLAY_NAME, values.get(CURRENT_REFERENCE_DISPLAY_NAME));
		inverse.put(CURRENT_REFERENCE_DISPLAY_NAME, values.get(PREVIOUS_REFERENCE_DISPLAY_NAME));
		return inverse;
	}

	private static Map<String, String> arguments(Map<String, String> values) {
		Map<String, String> copy = new TreeMap<>(Map.copyOf(values));
		if (!copy.containsKey("displayName") || copy.get("displayName").isBlank()) {
			throw new IllegalArgumentException("Position displayName must be captured in display arguments");
		}
		return Collections.unmodifiableMap(copy);
	}
}

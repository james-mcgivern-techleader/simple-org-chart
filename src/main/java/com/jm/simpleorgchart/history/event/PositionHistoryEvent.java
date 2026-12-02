package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Position;

public sealed interface PositionHistoryEvent extends OrganisationHistoryEvent
		permits PositionHistoryEvent.Created, PositionHistoryEvent.ManagerChanged,
		PositionHistoryEvent.TeamChanged, PositionHistoryEvent.JobRoleChanged, PositionHistoryEvent.Deleted {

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
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.manager-changed"; }
		@Override public PositionHistoryEvent inverse() { return new ManagerChanged(current, previous, displayArguments); }
	}

	record TeamChanged(Position previous, Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public TeamChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Position expected = new Position(previous.id(), previous.managerPositionId(), current.teamId(), previous.jobRoleId());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated position fields");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.team-changed"; }
		@Override public PositionHistoryEvent inverse() { return new TeamChanged(current, previous, displayArguments); }
	}

	record JobRoleChanged(Position previous, Position current, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public JobRoleChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			Position expected = new Position(previous.id(), previous.managerPositionId(), previous.teamId(), current.jobRoleId());
			if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated position fields");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.job-role-changed"; }
		@Override public PositionHistoryEvent inverse() { return new JobRoleChanged(current, previous, displayArguments); }
	}

	record Deleted(Position previous, Map<String, String> displayArguments) implements PositionHistoryEvent {
		public Deleted {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "position.deleted"; }
		@Override public PositionHistoryEvent inverse() { return new Created(previous, displayArguments); }
	}

	private static Map<String, String> arguments(Map<String, String> values) {
		Map<String, String> copy = new TreeMap<>(Map.copyOf(values));
		if (!copy.containsKey("displayName") || copy.get("displayName").isBlank()) {
			throw new IllegalArgumentException("Position displayName must be captured in display arguments");
		}
		return Collections.unmodifiableMap(copy);
	}
}

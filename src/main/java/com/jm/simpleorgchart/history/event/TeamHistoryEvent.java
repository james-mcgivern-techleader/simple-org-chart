package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Team;

public sealed interface TeamHistoryEvent extends OrganisationHistoryEvent
		permits TeamHistoryEvent.Created, TeamHistoryEvent.DetailsChanged, TeamHistoryEvent.Deleted {

	default Team previous() { return null; }
	default Team current() { return null; }
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() {
		Team snapshot = current() == null ? previous() : current();
		return new HistorySubject("team", snapshot.id(), snapshot.name());
	}

	record Created(Team current, Map<String, String> displayArguments) implements TeamHistoryEvent {
		public Created {
			Objects.requireNonNull(current, "Current snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "team.created"; }
		@Override public TeamHistoryEvent inverse() { return new Deleted(current, displayArguments); }
	}

	record DetailsChanged(Team previous, Team current, Map<String, String> displayArguments) implements TeamHistoryEvent {
		public DetailsChanged {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "team.details-changed"; }
		@Override public TeamHistoryEvent inverse() { return new DetailsChanged(current, previous, displayArguments); }
	}

	record Deleted(Team previous, Map<String, String> displayArguments) implements TeamHistoryEvent {
		public Deleted {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "team.deleted"; }
		@Override public TeamHistoryEvent inverse() { return new Created(previous, displayArguments); }
	}

	private static Map<String, String> arguments(Map<String, String> values) {
		Map<String, String> copy = new TreeMap<>(Map.copyOf(values));
		return Collections.unmodifiableMap(copy);
	}
}

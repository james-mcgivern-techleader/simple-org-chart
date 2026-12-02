package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.JobRole;

public sealed interface JobRoleHistoryEvent extends OrganisationHistoryEvent
		permits JobRoleHistoryEvent.Created, JobRoleHistoryEvent.Renamed, JobRoleHistoryEvent.Deleted {

	default JobRole previous() { return null; }
	default JobRole current() { return null; }
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() {
		JobRole snapshot = current() == null ? previous() : current();
		return new HistorySubject("job-role", snapshot.id(), snapshot.name());
	}

	record Created(JobRole current, Map<String, String> displayArguments) implements JobRoleHistoryEvent {
		public Created {
			Objects.requireNonNull(current, "Current snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "job-role.created"; }
		@Override public JobRoleHistoryEvent inverse() { return new Deleted(current, displayArguments); }
	}

	record Renamed(JobRole previous, JobRole current, Map<String, String> displayArguments) implements JobRoleHistoryEvent {
		public Renamed {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			Objects.requireNonNull(current, "Current snapshot is required");
			if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "job-role.renamed"; }
		@Override public JobRoleHistoryEvent inverse() { return new Renamed(current, previous, displayArguments); }
	}

	record Deleted(JobRole previous, Map<String, String> displayArguments) implements JobRoleHistoryEvent {
		public Deleted {
			Objects.requireNonNull(previous, "Previous snapshot is required");
			displayArguments = arguments(displayArguments);
		}
		@Override public String stableType() { return "job-role.deleted"; }
		@Override public JobRoleHistoryEvent inverse() { return new Created(previous, displayArguments); }
	}

	private static Map<String, String> arguments(Map<String, String> values) {
		Map<String, String> copy = new TreeMap<>(Map.copyOf(values));
		return Collections.unmodifiableMap(copy);
	}
}

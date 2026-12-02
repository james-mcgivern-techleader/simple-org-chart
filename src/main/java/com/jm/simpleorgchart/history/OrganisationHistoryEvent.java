package com.jm.simpleorgchart.history;

import java.util.Map;

/** Persistence-neutral semantic change. Every v1 structural event has a deterministic inverse. */
public interface OrganisationHistoryEvent {
	String stableType();
	int schemaVersion();
	HistorySubject subject();
	Map<String, String> displayArguments();
	OrganisationHistoryEvent inverse();
}

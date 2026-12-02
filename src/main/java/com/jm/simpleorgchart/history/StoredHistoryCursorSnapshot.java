package com.jm.simpleorgchart.history;

/** One database statement's view; a null cursor represents a missing projection, not revision zero. */
record StoredHistoryCursorSnapshot(long organisationRevision, StoredHistoryCursor cursor) { }

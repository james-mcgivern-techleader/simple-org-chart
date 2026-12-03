package com.jm.simpleorgchart.history;

/** canonicalJson is the bounded manifest, never the aggregate organisation state document. */
record StoredHistoryCheckpoint(long revision, CheckpointReason reason, int schemaVersion, String canonicalJson) { }

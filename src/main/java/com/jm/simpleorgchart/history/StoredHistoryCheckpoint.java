package com.jm.simpleorgchart.history;

record StoredHistoryCheckpoint(long revision, CheckpointReason reason, int schemaVersion, String canonicalJson) { }

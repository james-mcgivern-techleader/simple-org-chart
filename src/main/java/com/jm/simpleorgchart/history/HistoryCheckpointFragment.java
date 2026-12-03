package com.jm.simpleorgchart.history;

/** Immutable bytes and integrity metadata for one ordered part of the canonical checkpoint stream. */
record HistoryCheckpointFragment(long index, int schemaVersion, int byteLength, String sha256, byte[] payload) {
    HistoryCheckpointFragment { payload = payload.clone(); }
    @Override public byte[] payload() { return payload.clone(); }
}

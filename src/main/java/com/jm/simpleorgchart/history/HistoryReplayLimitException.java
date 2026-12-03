package com.jm.simpleorgchart.history;

/** A resource limit is terminal, including when a parser wraps a failure from its input stream. */
final class HistoryReplayLimitException extends IllegalStateException {
    HistoryReplayLimitException() { super("History replay blocked: REPLAY_LIMIT"); }
}

package com.jm.simpleorgchart.history.compare;

import java.time.Instant;

/** The requested instant and the immutable committed revision actually displayed. */
public record HistoryBoundary(Instant requestedAt, long revision, Instant committedAt) { }

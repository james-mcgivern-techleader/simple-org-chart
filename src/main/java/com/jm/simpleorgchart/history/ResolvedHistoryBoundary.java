package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ResolvedHistoryBoundary(long revision, UUID changeSetId, Instant committedAt) {
    public ResolvedHistoryBoundary {
        if (revision < 0) throw new IllegalArgumentException("History revision must be nonnegative");
        Objects.requireNonNull(changeSetId); Objects.requireNonNull(committedAt);
    }
}

package com.jm.simpleorgchart.history;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The reviewed selection and expected organisation revision are part of the retry identity. */
public record HistoryRangeCommand(UUID actorId, long expectedRevision, List<UUID> targetChangeSetIds, UUID idempotencyKey) {
    public HistoryRangeCommand {
        Objects.requireNonNull(actorId); Objects.requireNonNull(idempotencyKey);
        targetChangeSetIds = List.copyOf(targetChangeSetIds);
        if (expectedRevision < 0 || targetChangeSetIds.isEmpty() || targetChangeSetIds.size() > OrganisationHistoryStore.MAX_RANGE_SIZE
                || targetChangeSetIds.stream().distinct().count() != targetChangeSetIds.size())
            throw new IllegalArgumentException("History range must contain distinct, ordered, bounded targets");
    }
}

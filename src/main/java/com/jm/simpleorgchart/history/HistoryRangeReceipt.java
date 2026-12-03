package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.jm.simpleorgchart.history.api.HistoryHeadResponse;

/** Immutable view of durable progress; current head may have advanced since the range stopped. */
public record HistoryRangeReceipt(UUID receiptId, OrganisationChangeKind operation, long expectedRevision, Instant createdAt,
        Status status, int completedCount, int failedCount, int unstartedCount, List<Item> items, HistoryHeadResponse head) {
    public HistoryRangeReceipt { items = List.copyOf(items); }
    public enum Status { IN_PROGRESS, COMPLETED, FAILED, STALE }
    public enum ItemStatus { UNSTARTED, COMPLETED, FAILED, STALE }
    public record Item(int index, UUID targetChangeSetId, ItemStatus status, UUID controlChangeSetId,
            Long resultingRevision, String failureCode, String failureMessage) { }
}

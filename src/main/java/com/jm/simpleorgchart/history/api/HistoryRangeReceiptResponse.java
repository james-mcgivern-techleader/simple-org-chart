package com.jm.simpleorgchart.history.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.jm.simpleorgchart.history.HistoryRangeReceipt;
import com.jm.simpleorgchart.history.OrganisationChangeKind;

public record HistoryRangeReceiptResponse(UUID receiptId, OrganisationChangeKind operation, long expectedRevision,
        Instant createdAt, HistoryRangeReceipt.Status status, int completedCount, int failedCount, int unstartedCount,
        List<HistoryRangeReceipt.Item> items, HistoryHeadResponse head) {
    public HistoryRangeReceiptResponse { items=List.copyOf(items); }
    public static HistoryRangeReceiptResponse from(HistoryRangeReceipt receipt) {
        return new HistoryRangeReceiptResponse(receipt.receiptId(),receipt.operation(),receipt.expectedRevision(),receipt.createdAt(),
                receipt.status(),receipt.completedCount(),receipt.failedCount(),receipt.unstartedCount(),receipt.items(),receipt.head());
    }
}

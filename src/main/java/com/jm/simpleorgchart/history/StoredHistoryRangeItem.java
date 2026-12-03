package com.jm.simpleorgchart.history;

import java.util.UUID;

record StoredHistoryRangeItem(UUID receiptId, int itemIndex, UUID targetChangeSetId, HistoryRangeItemStatus status,
		UUID controlChangeSetId, Long resultingRevision, String failureCode, UUID id) { }

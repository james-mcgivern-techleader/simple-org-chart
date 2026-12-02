package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Immutable request identity. Ordered targets and execution results live in receipt items. */
record StoredHistoryRangeReceipt(UUID id, UUID actorId, UUID idempotencyKey, OrganisationChangeKind operation,
		String requestFingerprint, long expectedRevision, Instant createdAt) {
	StoredHistoryRangeReceipt {
		Objects.requireNonNull(id);
		Objects.requireNonNull(actorId);
		Objects.requireNonNull(idempotencyKey);
		Objects.requireNonNull(createdAt);
		Objects.requireNonNull(requestFingerprint);
		if ((operation != OrganisationChangeKind.UNDO && operation != OrganisationChangeKind.REDO)
				|| expectedRevision < 0 || !requestFingerprint.matches("[0-9a-f]{64}")) {
			throw new IllegalArgumentException("Invalid history range request");
		}
	}
}

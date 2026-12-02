package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

/** Revision is the last ledger revision, not the revision of the logical active action. */
record StoredHistoryCursor(long revision, UUID activeChangeSetId, UUID nextRedoChangeSetId) {
	StoredHistoryCursor {
		Objects.requireNonNull(activeChangeSetId);
		if (revision < 0 || activeChangeSetId.equals(nextRedoChangeSetId)) throw new IllegalArgumentException("Invalid history cursor");
	}
}

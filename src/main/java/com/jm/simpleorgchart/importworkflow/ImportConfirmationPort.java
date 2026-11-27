package com.jm.simpleorgchart.importworkflow;

import java.util.Optional;
import java.util.UUID;

public interface ImportConfirmationPort<P extends ImportPreviewState, RECEIPT, RESULT> {

	Optional<RECEIPT> findReceipt(UUID actorId, ImportIdempotencyKey key);

	Optional<RECEIPT> findReceiptByPreviewAndActor(UUID previewId, UUID actorId);

	boolean matches(RECEIPT receipt, ConfirmationFingerprint fingerprint);

	RESULT receiptResult(RECEIPT receipt);

	void requireConfirmable(P preview);

	ImportConfirmationOutcome<RESULT> apply(ImportConfirmationRequest<P> request);

	P confirmedCopy(P preview);
}

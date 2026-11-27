package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class ImportConfirmationCoordinator<P extends ImportPreviewState, RECEIPT, RESULT> {

	private final ImportType importType;
	private final ImportPreviewSession<P> session;
	private final ImportConfirmationPort<P, RECEIPT, RESULT> port;
	private final ImportConfirmationAudit<RESULT> audit;

	public ImportConfirmationCoordinator(
			ImportType importType,
			ImportPreviewSession<P> session,
			ImportConfirmationPort<P, RECEIPT, RESULT> port,
			ImportConfirmationAudit<RESULT> audit) {
		this.importType = Objects.requireNonNull(importType, "Import type is required");
		this.session = Objects.requireNonNull(session, "Preview session is required");
		this.port = Objects.requireNonNull(port, "Confirmation port is required");
		this.audit = Objects.requireNonNull(audit, "Confirmation audit is required");
	}

	public RESULT confirm(UUID actorId, UUID previewId, ImportIdempotencyKey key, StrongEtag ifMatch) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(previewId, "Preview ID is required");
		Objects.requireNonNull(key, "Idempotency key is required");
		Objects.requireNonNull(ifMatch, "If-Match is required");
		long startedAt = audit.start();
		try {
			ImportConfirmationOutcome<RESULT> outcome =
					ImportConfirmationJdbcErrorSuppression.withinConfirmationPersistence(
							() -> confirmOutcome(actorId, previewId, key, ifMatch));
			audit.success(outcome, startedAt);
			return outcome.result();
		}
		catch (ImportProtocolException exception) {
			audit.failure(exception.failure(), startedAt);
			throw exception;
		}
		catch (RuntimeException exception) {
			audit.failure(ImportProtocolFailure.CONFIRMATION_FAILED, startedAt);
			throw ImportProtocolException.of(importType, ImportProtocolFailure.CONFIRMATION_FAILED);
		}
	}

	private ImportConfirmationOutcome<RESULT> confirmOutcome(
			UUID actorId,
			UUID previewId,
			ImportIdempotencyKey key,
			StrongEtag ifMatch) {
		ConfirmationFingerprint fingerprint = ConfirmationFingerprint.from(previewId, ifMatch);
		Optional<RECEIPT> receipt = port.findReceipt(actorId, key);
		if (receipt.isPresent()) {
			return replay(receipt.orElseThrow(), fingerprint);
		}

		Optional<ImportConfirmationOutcome<RESULT>> claimed = session.withCurrentPreview(
				actorId,
				previewId,
				preview -> confirmCaptured(actorId, key, fingerprint, ifMatch, preview));
		if (claimed.isPresent()) {
			return claimed.orElseThrow();
		}

		Optional<RECEIPT> raced = port.findReceipt(actorId, key);
		if (raced.isPresent()) {
			return replay(raced.orElseThrow(), fingerprint);
		}
		if (port.findReceiptByPreviewAndActor(previewId, actorId).isPresent()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
		throw failure(ImportProtocolFailure.PREVIEW_NOT_FOUND);
	}

	private ImportConfirmationOutcome<RESULT> confirmCaptured(
			UUID actorId,
			ImportIdempotencyKey key,
			ConfirmationFingerprint fingerprint,
			StrongEtag ifMatch,
			P preview) {
		Optional<RECEIPT> raced = port.findReceipt(actorId, key);
		if (raced.isPresent()) {
			return replay(raced.orElseThrow(), fingerprint);
		}
		port.requireConfirmable(preview);
		ImportConfirmationOutcome<RESULT> outcome = port.apply(
				new ImportConfirmationRequest<>(actorId, key, fingerprint, ifMatch, preview));
		if (outcome.applied()) {
			P confirmed = Objects.requireNonNull(port.confirmedCopy(preview), "Confirmed preview is required");
			if (!session.replacePreviewIfCurrent(actorId, preview, confirmed)) {
				throw new IllegalStateException("Captured import preview could not be marked confirmed");
			}
		}
		return outcome;
	}

	private ImportConfirmationOutcome<RESULT> replay(RECEIPT receipt, ConfirmationFingerprint fingerprint) {
		if (!port.matches(receipt, fingerprint)) {
			throw failure(ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED);
		}
		return new ImportConfirmationOutcome<>(port.receiptResult(receipt), false);
	}

	private ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(importType, failure);
	}
}

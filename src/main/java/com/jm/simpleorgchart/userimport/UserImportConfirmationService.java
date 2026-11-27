package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationJdbcErrorSuppression;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class UserImportConfirmationService {

	private final UserImportConfirmationReceiptRepository receiptRepository;
	private final UserImportWorkflowSession session;
	private final UserImportConfirmationApplier applier;

	public UserImportConfirmationService(
			UserImportConfirmationReceiptRepository receiptRepository,
			UserImportWorkflowSession session,
			UserImportConfirmationApplier applier) {
		this.receiptRepository = Objects.requireNonNull(receiptRepository, "Receipt repository is required");
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.applier = Objects.requireNonNull(applier, "Confirmation applier is required");
	}

	public UserImportConfirmationResult confirm(
			UUID actorId,
			UUID previewId,
			ImportIdempotencyKey key,
			StrongEtag ifMatch) {
		long startedAt = UserImportConfirmationAudit.start();
		try {
			ImportConfirmationOutcome<UserImportConfirmationResult> outcome =
					ImportConfirmationJdbcErrorSuppression.withinConfirmationPersistence(
							() -> confirmOutcome(actorId, previewId, key, ifMatch));
			UserImportConfirmationAudit.logSuccess(outcome, startedAt);
			return outcome.result();
		} catch (UserImportConfirmationPreconditionException exception) {
			UserImportConfirmationAudit.logFailure("precondition_failed", startedAt);
			throw exception;
		} catch (UserImportIdempotencyKeyReusedException exception) {
			UserImportConfirmationAudit.logFailure("idempotency_conflict", startedAt);
			throw exception;
		} catch (UserImportPreviewNotFoundException
				| UserImportPreviewNotConfirmableException
				| UserImportAlreadyConfirmedException exception) {
			UserImportConfirmationAudit.logFailure("failed", startedAt);
			throw exception;
		} catch (RuntimeException exception) {
			UserImportConfirmationAudit.logFailure("failed", startedAt);
			throw new UserImportConfirmationFailedException();
		}
	}

	private ImportConfirmationOutcome<UserImportConfirmationResult> confirmOutcome(
			UUID actorId,
			UUID previewId,
			ImportIdempotencyKey key,
			StrongEtag ifMatch) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(key, "Idempotency key is required");
		ConfirmationFingerprint fingerprint = ConfirmationFingerprint.from(previewId, ifMatch);
		ConfirmationReceiptId receiptId = new ConfirmationReceiptId(actorId, key.value());
		Optional<UserImportConfirmationReceipt> receipt = receiptRepository.findById(receiptId);
		if (receipt.isPresent()) {
			return replay(receipt.orElseThrow(), fingerprint);
		}

		Optional<StoredUserImportPreview> currentPreview = session.current(actorId)
				.filter(StoredUserImportPreview.class::isInstance)
				.map(StoredUserImportPreview.class::cast)
				.filter(current -> current.actorId().equals(actorId))
				.filter(current -> current.id().equals(previewId));
		if (currentPreview.isEmpty()) {
			return receiptRepository.findById(receiptId)
					.map(found -> replay(found, fingerprint))
					.orElseThrow(UserImportPreviewNotFoundException::new);
		}
		return session.withCurrentPreview(actorId, previewId, preview -> {
			if (preview.proposal().isEmpty()) {
				throw new UserImportPreviewNotConfirmableException();
			}
			if (preview.confirmed()) {
				return receiptRepository.findById(receiptId)
						.map(found -> replay(found, fingerprint))
						.orElseThrow(UserImportAlreadyConfirmedException::new);
			}
			ImportConfirmationOutcome<UserImportConfirmationResult> outcome = applier.confirm(new UserImportConfirmationCommand(
					actorId, key, fingerprint, ifMatch, preview));
			if (outcome.applied()) {
				session.replacePreviewIfCurrent(actorId, preview, preview.withConfirmed());
			}
			return outcome;
		}).orElseGet(() -> receiptRepository.findById(receiptId)
				.map(found -> replay(found, fingerprint))
				.orElseThrow(UserImportPreviewNotFoundException::new));
	}

	private static ImportConfirmationOutcome<UserImportConfirmationResult> replay(
			UserImportConfirmationReceipt receipt,
			ConfirmationFingerprint fingerprint) {
		if (receipt.matches(fingerprint)) {
			return new ImportConfirmationOutcome<>(receipt.result(), false);
		}
		throw new UserImportIdempotencyKeyReusedException();
	}

}

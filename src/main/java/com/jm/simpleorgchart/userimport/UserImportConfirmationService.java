package com.jm.simpleorgchart.userimport;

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
			UserImportIdempotencyKey key,
			UserImportStrongEtag ifMatch) {
		long startedAt = UserImportConfirmationAudit.start();
		try {
			UserImportConfirmationOutcome outcome =
					UserImportConfirmationJdbcErrorSuppression.withinConfirmationPersistence(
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

	private UserImportConfirmationOutcome confirmOutcome(
			UUID actorId,
			UUID previewId,
			UserImportIdempotencyKey key,
			UserImportStrongEtag ifMatch) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(key, "Idempotency key is required");
		UserImportConfirmationFingerprint fingerprint = UserImportConfirmationFingerprint.from(previewId, ifMatch);
		UserImportConfirmationReceiptId receiptId = new UserImportConfirmationReceiptId(actorId, key.value());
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
			UserImportConfirmationOutcome outcome = applier.confirm(new UserImportConfirmationCommand(
					actorId, key, fingerprint, ifMatch, preview));
			if (outcome.applied()) {
				session.confirmIfCurrent(actorId, previewId);
			}
			return outcome;
		}).orElseGet(() -> receiptRepository.findById(receiptId)
				.map(found -> replay(found, fingerprint))
				.orElseThrow(UserImportPreviewNotFoundException::new));
	}

	private static UserImportConfirmationOutcome replay(
			UserImportConfirmationReceipt receipt,
			UserImportConfirmationFingerprint fingerprint) {
		if (receipt.matches(fingerprint)) {
			return new UserImportConfirmationOutcome(receipt.result(), false);
		}
		throw new UserImportIdempotencyKeyReusedException();
	}

}

package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class UserImportConfirmationService {

	private static final Logger LOGGER = LoggerFactory.getLogger(UserImportConfirmationService.class);

	private final UserImportConfirmationReceiptRepository receiptRepository;
	private final UserImportPreviewSession session;
	private final UserImportSnapshotReader snapshotReader;
	private final UserImportConfirmationApplier applier;

	public UserImportConfirmationService(
			UserImportConfirmationReceiptRepository receiptRepository,
			UserImportPreviewSession session,
			UserImportSnapshotReader snapshotReader,
			UserImportConfirmationApplier applier) {
		this.receiptRepository = Objects.requireNonNull(receiptRepository, "Receipt repository is required");
		this.session = Objects.requireNonNull(session, "Preview session is required");
		this.snapshotReader = Objects.requireNonNull(snapshotReader, "Snapshot reader is required");
		this.applier = Objects.requireNonNull(applier, "Confirmation applier is required");
	}

	public UserImportConfirmationResult confirm(
			UUID actorId,
			UUID previewId,
			UserImportIdempotencyKey key,
			UserImportStrongEtag ifMatch) {
		long startedAt = System.nanoTime();
		try {
			UserImportConfirmationOutcome outcome = confirmOutcome(actorId, previewId, key, ifMatch);
			logSuccess(outcome, elapsedMillis(startedAt));
			return outcome.result();
		} catch (UserImportConfirmationPreconditionException exception) {
			logFailure("precondition_failed", startedAt);
			throw exception;
		} catch (UserImportIdempotencyKeyReusedException exception) {
			logFailure("idempotency_conflict", startedAt);
			throw exception;
		} catch (RuntimeException exception) {
			logFailure("failed", startedAt);
			throw exception;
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
		Optional<UserImportConfirmationReceipt> receipt = receiptRepository.findById(
				new UserImportConfirmationReceiptId(actorId, key.value()));
		if (receipt.isPresent()) {
			return replay(receipt.orElseThrow(), fingerprint);
		}

		StoredUserImportPreview preview = session.current(actorId)
				.filter(current -> current.actorId().equals(actorId))
				.filter(current -> current.id().equals(previewId))
				.orElseThrow(UserImportPreviewNotFoundException::new);
		if (preview.proposal().isEmpty()) {
			throw new UserImportPreviewNotConfirmableException();
		}
		if (preview.confirmed()) {
			throw new UserImportAlreadyConfirmedException();
		}

		long currentRevision = snapshotReader.currentRevision();
		if (!Long.valueOf(currentRevision).equals(preview.capturedOrganisationRevision())) {
			throw new UserImportConfirmationPreconditionException();
		}
		UserImportStrongEtag expected = UserImportStrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(preview, currentRevision)));
		if (!expected.equals(ifMatch)) {
			throw new UserImportConfirmationPreconditionException();
		}

		UserImportConfirmationOutcome outcome = applier.confirm(new UserImportConfirmationCommand(
				actorId, key, fingerprint, ifMatch, preview));
		if (outcome.applied()) {
			session.confirmIfCurrent(actorId, previewId);
		}
		return outcome;
	}

	private static UserImportConfirmationOutcome replay(
			UserImportConfirmationReceipt receipt,
			UserImportConfirmationFingerprint fingerprint) {
		if (receipt.matches(fingerprint)) {
			return new UserImportConfirmationOutcome(receipt.result(), false);
		}
		throw new UserImportIdempotencyKeyReusedException();
	}

	private static void logSuccess(UserImportConfirmationOutcome outcome, long elapsedMillis) {
		UserImportConfirmationResult result = outcome.result();
		boolean changed = result.createdUsers() > 0
				|| result.updatedUsers() > 0
				|| result.createdJobRoles() > 0
				|| result.createdTeams() > 0;
		LOGGER.info(
				"operation=user_import_confirmation outcome={} createdUsers={} updatedUsers={} "
						+ "createdJobRoles={} createdTeams={} changed={} elapsedMs={}",
				outcome.applied() ? "applied" : "replayed",
				result.createdUsers(),
				result.updatedUsers(),
				result.createdJobRoles(),
				result.createdTeams(),
				changed,
				elapsedMillis);
	}

	private static void logFailure(String outcome, long startedAt) {
		LOGGER.info("operation=user_import_confirmation outcome={} elapsedMs={}",
				outcome, elapsedMillis(startedAt));
	}

	private static long elapsedMillis(long startedAt) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
	}
}

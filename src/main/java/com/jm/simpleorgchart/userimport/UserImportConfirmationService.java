package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class UserImportConfirmationService {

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
		return outcome.result();
	}

	private static UserImportConfirmationResult replay(
			UserImportConfirmationReceipt receipt,
			UserImportConfirmationFingerprint fingerprint) {
		if (receipt.matches(fingerprint)) {
			return receipt.result();
		}
		throw new UserImportIdempotencyKeyReusedException();
	}
}

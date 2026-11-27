package com.jm.simpleorgchart.userimport;

import java.util.Optional;
import java.util.UUID;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationPort;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationRequest;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

final class UserImportConfirmationProtocol implements ImportConfirmationPort<
		StoredUserImportPreview, UserImportConfirmationReceipt, UserImportConfirmationResult> {

	private final UserImportConfirmationReceiptRepository receipts;
	private final UserImportConfirmationApplier applier;

	UserImportConfirmationProtocol(
			UserImportConfirmationReceiptRepository receipts,
			UserImportConfirmationApplier applier) {
		this.receipts = receipts;
		this.applier = applier;
	}

	@Override
	public Optional<UserImportConfirmationReceipt> findReceipt(UUID actorId, ImportIdempotencyKey key) {
		return receipts.findById(new ConfirmationReceiptId(actorId, key.value()));
	}

	@Override
	public Optional<UserImportConfirmationReceipt> findReceiptByPreviewAndActor(UUID previewId, UUID actorId) {
		return receipts.findByPreviewIdAndIdActorId(previewId, actorId);
	}

	@Override
	public boolean matches(UserImportConfirmationReceipt receipt, ConfirmationFingerprint fingerprint) {
		return receipt.matches(fingerprint);
	}

	@Override
	public UserImportConfirmationResult receiptResult(UserImportConfirmationReceipt receipt) {
		return receipt.result();
	}

	@Override
	public void requireConfirmable(StoredUserImportPreview preview) {
		if (preview.proposal().isEmpty() || preview.confirmed()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
	}

	@Override
	public ImportConfirmationOutcome<UserImportConfirmationResult> apply(
			ImportConfirmationRequest<StoredUserImportPreview> request) {
		try {
			return applier.confirm(new UserImportConfirmationCommand(
					request.actorId(), request.idempotencyKey(), request.fingerprint(), request.ifMatch(), request.preview()));
		}
		catch (UserImportConfirmationPreconditionException exception) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		catch (UserImportAlreadyConfirmedException | UserImportPreviewNotConfirmableException exception) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
	}

	@Override
	public StoredUserImportPreview confirmedCopy(StoredUserImportPreview preview) {
		return preview.withConfirmed();
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
	}
}

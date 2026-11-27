package com.jm.simpleorgchart.orgimport;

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

final class OrganisationImportConfirmationProtocol implements ImportConfirmationPort<
		StoredOrganisationImportPreview, OrganisationImportConfirmationReceipt, OrganisationImportConfirmationResult> {

	private final OrganisationImportConfirmationReceiptRepository receipts;
	private final OrganisationImportConfirmationApplier applier;

	OrganisationImportConfirmationProtocol(
			OrganisationImportConfirmationReceiptRepository receipts,
			OrganisationImportConfirmationApplier applier) {
		this.receipts = receipts;
		this.applier = applier;
	}

	@Override
	public Optional<OrganisationImportConfirmationReceipt> findReceipt(UUID actorId, ImportIdempotencyKey key) {
		return receipts.findById(new ConfirmationReceiptId(actorId, key.value()));
	}

	@Override
	public Optional<OrganisationImportConfirmationReceipt> findReceiptByPreviewAndActor(
			UUID previewId,
			UUID actorId) {
		return receipts.findByPreviewIdAndIdActorId(previewId, actorId);
	}

	@Override
	public boolean matches(OrganisationImportConfirmationReceipt receipt, ConfirmationFingerprint fingerprint) {
		return receipt.matches(fingerprint);
	}

	@Override
	public OrganisationImportConfirmationResult receiptResult(OrganisationImportConfirmationReceipt receipt) {
		return receipt.result();
	}

	@Override
	public void requireConfirmable(StoredOrganisationImportPreview preview) {
		if (preview.confirmed() || !(preview.evaluation() instanceof OrganisationImportEvaluation.Accepted)) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
	}

	@Override
	public ImportConfirmationOutcome<OrganisationImportConfirmationResult> apply(
			ImportConfirmationRequest<StoredOrganisationImportPreview> request) {
		try {
			return applier.confirm(new OrganisationImportConfirmationCommand(
					request.actorId(), request.idempotencyKey(), request.fingerprint(), request.ifMatch(), request.preview()));
		}
		catch (OrganisationImportConfirmationPreconditionException exception) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		catch (OrganisationImportAlreadyConfirmedException | OrganisationImportPreviewNotConfirmableException exception) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
	}

	@Override
	public StoredOrganisationImportPreview confirmedCopy(StoredOrganisationImportPreview preview) {
		return new StoredOrganisationImportPreview(
				preview.id(), preview.actorId(), preview.document(), preview.existingEmailStrategy(), preview.snapshot(),
				preview.teamColourDecisions(), preview.evaluation(), true);
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.ORGANISATION, failure);
	}
}

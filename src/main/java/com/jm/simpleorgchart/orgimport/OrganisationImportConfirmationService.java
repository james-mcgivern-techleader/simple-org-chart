package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationJdbcErrorSuppression;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class OrganisationImportConfirmationService {

	private final OrganisationImportConfirmationReceiptRepository receipts;
	private final OrganisationImportWorkflowSession session;
	private final OrganisationImportConfirmationApplier applier;

	public OrganisationImportConfirmationService(OrganisationImportConfirmationReceiptRepository receipts,
			OrganisationImportWorkflowSession session, OrganisationImportConfirmationApplier applier) {
		this.receipts = receipts;
		this.session = session;
		this.applier = applier;
	}

	public OrganisationImportConfirmationResult confirm(UUID actorId, UUID previewId,
			ImportIdempotencyKey key, StrongEtag ifMatch) {
		try {
			var outcome = ImportConfirmationJdbcErrorSuppression.withinConfirmationPersistence(
					() -> confirmOutcome(actorId, previewId, key, ifMatch));
			OrganisationImportConfirmationAudit.success(outcome);
			return outcome.result();
		} catch (OrganisationImportConfirmationPreconditionException exception) {
			OrganisationImportConfirmationAudit.failure(OrganisationImportConfirmationAudit.Failure.PRECONDITION_FAILED);
			throw exception;
		} catch (OrganisationImportIdempotencyKeyReusedException exception) {
			OrganisationImportConfirmationAudit.failure(OrganisationImportConfirmationAudit.Failure.IDEMPOTENCY_CONFLICT);
			throw exception;
		} catch (OrganisationImportAlreadyConfirmedException | OrganisationImportPreviewNotFoundException
				| OrganisationImportPreviewNotConfirmableException exception) {
			OrganisationImportConfirmationAudit.failure(OrganisationImportConfirmationAudit.Failure.FAILED);
			throw exception;
		} catch (RuntimeException exception) {
			OrganisationImportConfirmationAudit.failure(OrganisationImportConfirmationAudit.Failure.FAILED);
			throw new OrganisationImportConfirmationFailedException();
		}
	}

	private ImportConfirmationOutcome<OrganisationImportConfirmationResult> confirmOutcome(UUID actorId, UUID previewId,
			ImportIdempotencyKey key, StrongEtag tag) {
		var fingerprint = ConfirmationFingerprint.from(previewId, tag);
		var id = new ConfirmationReceiptId(actorId, key.value());
		var receipt = receipts.findById(id);
		if (receipt.isPresent()) {
			return replay(receipt.get(), fingerprint);
		}
		return session.withCurrentPreview(actorId, previewId, preview -> {
			var outcome = applier.confirm(new OrganisationImportConfirmationCommand(actorId, key, fingerprint, tag, preview));
			session.replacePreviewIfCurrent(actorId, preview, new StoredOrganisationImportPreview(
					preview.id(), preview.actorId(), preview.document(), preview.existingEmailStrategy(),
					preview.snapshot(), preview.teamColourDecisions(), preview.evaluation(), true));
			return outcome;
		}).orElseGet(() -> {
			// Another request may have committed while this request waited for the session monitor.
			var raced = receipts.findById(id);
			if (raced.isPresent()) {
				return replay(raced.get(), fingerprint);
			}
			if (receipts.existsByPreviewIdAndIdActorId(previewId, actorId)) {
				throw new OrganisationImportAlreadyConfirmedException();
			}
			throw new OrganisationImportPreviewNotFoundException();
		});
	}

	private static ImportConfirmationOutcome<OrganisationImportConfirmationResult> replay(OrganisationImportConfirmationReceipt receipt,
			ConfirmationFingerprint fingerprint) {
		if (!receipt.matches(fingerprint)) {
			throw new OrganisationImportIdempotencyKeyReusedException();
		}
		return new ImportConfirmationOutcome<>(receipt.result(), false);
	}
}

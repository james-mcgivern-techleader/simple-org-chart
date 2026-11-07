package com.jm.simpleorgchart.orgimport;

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
			OrganisationImportIdempotencyKey key, OrganisationImportStrongEtag ifMatch) {
		try {
			var outcome = OrganisationImportConfirmationJdbcErrorSuppression.withinConfirmationPersistence(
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

	private OrganisationImportConfirmationOutcome confirmOutcome(UUID actorId, UUID previewId,
			OrganisationImportIdempotencyKey key, OrganisationImportStrongEtag tag) {
		var fingerprint = OrganisationImportConfirmationFingerprint.from(previewId, tag);
		var id = new OrganisationImportConfirmationReceiptId(actorId, key.value());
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

	private static OrganisationImportConfirmationOutcome replay(OrganisationImportConfirmationReceipt receipt,
			OrganisationImportConfirmationFingerprint fingerprint) {
		if (!receipt.matches(fingerprint)) {
			throw new OrganisationImportIdempotencyKeyReusedException();
		}
		return new OrganisationImportConfirmationOutcome(receipt.result(), false);
	}
}

package com.jm.simpleorgchart.orgimport;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationCoordinator;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

@Service
public class OrganisationImportConfirmationService {

	private final ImportConfirmationCoordinator<
			StoredOrganisationImportPreview,
			OrganisationImportConfirmationReceipt,
			OrganisationImportConfirmationResult> coordinator;

	public OrganisationImportConfirmationService(
			OrganisationImportConfirmationReceiptRepository receipts,
			OrganisationImportWorkflowSession session,
			OrganisationImportConfirmationApplier applier) {
		coordinator = new ImportConfirmationCoordinator<>(
				ImportType.ORGANISATION,
				session,
				new OrganisationImportConfirmationProtocol(receipts, applier),
				OrganisationImportConfirmationAudit.adapter());
	}

	public OrganisationImportConfirmationResult confirm(
			UUID actorId,
			UUID previewId,
			ImportIdempotencyKey key,
			StrongEtag ifMatch) {
		return coordinator.confirm(actorId, previewId, key, ifMatch);
	}
}

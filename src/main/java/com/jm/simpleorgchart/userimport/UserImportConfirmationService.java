package com.jm.simpleorgchart.userimport;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationCoordinator;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

@Service
public class UserImportConfirmationService {

	private final ImportConfirmationCoordinator<
			StoredUserImportPreview, UserImportConfirmationReceipt, UserImportConfirmationResult> coordinator;

	public UserImportConfirmationService(
			UserImportConfirmationReceiptRepository receipts,
			UserImportWorkflowSession session,
			UserImportConfirmationApplier applier) {
		coordinator = new ImportConfirmationCoordinator<>(
				ImportType.USERS,
				session,
				new UserImportConfirmationProtocol(receipts, applier),
				UserImportConfirmationAudit.adapter());
	}

	public UserImportConfirmationResult confirm(
			UUID actorId,
			UUID previewId,
			ImportIdempotencyKey key,
			StrongEtag ifMatch) {
		return coordinator.confirm(actorId, previewId, key, ifMatch);
	}
}

package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganisationImportConfirmationReceiptRepository
		extends JpaRepository<OrganisationImportConfirmationReceipt, ConfirmationReceiptId> {

	Optional<OrganisationImportConfirmationReceipt> findByPreviewId(UUID previewId);
	Optional<OrganisationImportConfirmationReceipt> findByPreviewIdAndIdActorId(UUID previewId, UUID actorId);
	boolean existsByPreviewIdAndIdActorId(UUID previewId, UUID actorId);
}

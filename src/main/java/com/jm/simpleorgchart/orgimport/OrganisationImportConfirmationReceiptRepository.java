package com.jm.simpleorgchart.orgimport;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganisationImportConfirmationReceiptRepository
		extends JpaRepository<OrganisationImportConfirmationReceipt, OrganisationImportConfirmationReceiptId> {

	Optional<OrganisationImportConfirmationReceipt> findByPreviewId(UUID previewId);
	boolean existsByPreviewIdAndIdActorId(UUID previewId, UUID actorId);
}

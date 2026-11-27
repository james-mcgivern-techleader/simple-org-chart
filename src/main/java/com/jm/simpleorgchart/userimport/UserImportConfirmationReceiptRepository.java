package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserImportConfirmationReceiptRepository
		extends JpaRepository<UserImportConfirmationReceipt, ConfirmationReceiptId> {

	Optional<UserImportConfirmationReceipt> findByPreviewId(UUID previewId);

	Optional<UserImportConfirmationReceipt> findByPreviewIdAndIdActorId(UUID previewId, UUID actorId);
}

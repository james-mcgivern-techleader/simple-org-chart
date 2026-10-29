package com.jm.simpleorgchart.userimport;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserImportConfirmationReceiptRepository
		extends JpaRepository<UserImportConfirmationReceipt, UserImportConfirmationReceiptId> {

	Optional<UserImportConfirmationReceipt> findByPreviewId(UUID previewId);
}

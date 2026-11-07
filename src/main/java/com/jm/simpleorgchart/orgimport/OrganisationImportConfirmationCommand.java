package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.UUID;

public record OrganisationImportConfirmationCommand(
		UUID actorId,
		OrganisationImportIdempotencyKey idempotencyKey,
		OrganisationImportConfirmationFingerprint fingerprint,
		OrganisationImportStrongEtag ifMatch,
		StoredOrganisationImportPreview preview) {

	public OrganisationImportConfirmationCommand {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(idempotencyKey, "Idempotency key is required");
		Objects.requireNonNull(fingerprint, "Fingerprint is required");
		Objects.requireNonNull(ifMatch, "If-Match is required");
		Objects.requireNonNull(preview, "Stored preview is required");
	}
}

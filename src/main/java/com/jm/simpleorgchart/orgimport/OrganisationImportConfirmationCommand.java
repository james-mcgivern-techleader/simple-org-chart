package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.util.Objects;
import java.util.UUID;

public record OrganisationImportConfirmationCommand(
		UUID actorId,
		ImportIdempotencyKey idempotencyKey,
		ConfirmationFingerprint fingerprint,
		StrongEtag ifMatch,
		StoredOrganisationImportPreview preview) {

	public OrganisationImportConfirmationCommand {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(idempotencyKey, "Idempotency key is required");
		Objects.requireNonNull(fingerprint, "Fingerprint is required");
		Objects.requireNonNull(ifMatch, "If-Match is required");
		Objects.requireNonNull(preview, "Stored preview is required");
	}
}

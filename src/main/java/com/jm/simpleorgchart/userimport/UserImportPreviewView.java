package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportPreviewView(
		StoredUserImportPreview preview,
		long currentOrganisationRevision) {

	public UserImportPreviewView {
		Objects.requireNonNull(preview, "Stored preview is required");
		if (currentOrganisationRevision < 0) {
			throw new IllegalArgumentException("Current organisation revision must not be negative");
		}
	}

	public boolean valid() {
		return preview.valid();
	}

	public boolean stale() {
		return currentOrganisationRevision != preview.capturedOrganisationRevision();
	}

	public boolean confirmed() {
		return preview.confirmed();
	}

	public boolean confirmable() {
		return valid() && !stale() && !confirmed();
	}
}

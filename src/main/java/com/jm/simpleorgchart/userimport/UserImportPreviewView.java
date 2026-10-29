package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportPreviewView(
		StoredUserImportPreview preview,
		Long currentOrganisationRevision) {

	public UserImportPreviewView {
		Objects.requireNonNull(preview, "Stored preview is required");
		if ((preview.capturedOrganisationRevision() == null) != (currentOrganisationRevision == null)) {
			throw new IllegalArgumentException(
					"Captured and current organisation revisions must either both be present or both be absent");
		}
		if (currentOrganisationRevision != null && currentOrganisationRevision < 0) {
			throw new IllegalArgumentException("Current organisation revision must not be negative");
		}
	}

	public boolean valid() {
		return preview.valid();
	}

	public boolean stale() {
		return currentOrganisationRevision != null
				&& !currentOrganisationRevision.equals(preview.capturedOrganisationRevision());
	}

	public boolean confirmed() {
		return preview.confirmed();
	}

	public boolean confirmable() {
		return valid() && !stale() && !confirmed();
	}

	public boolean revalidatable() {
		return preview.revalidatable();
	}
}

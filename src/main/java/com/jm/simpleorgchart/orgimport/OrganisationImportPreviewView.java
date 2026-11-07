package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

public record OrganisationImportPreviewView(StoredOrganisationImportPreview preview, long currentOrganisationRevision) {
	public OrganisationImportPreviewView { Objects.requireNonNull(preview, "Preview is required"); }
	public boolean valid() { return preview.evaluation() instanceof OrganisationImportEvaluation.Accepted; }
	public boolean stale() { return preview.snapshot().organisationRevision() != currentOrganisationRevision; }
	public boolean confirmable() { return valid() && !stale() && !preview.confirmed(); }
	public boolean revalidatable() { return !preview.confirmed(); }
}

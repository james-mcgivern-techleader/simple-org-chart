package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

public record OrganisationImportDraftView(StoredOrganisationImportDraft draft) {
	public OrganisationImportDraftView { Objects.requireNonNull(draft, "Draft is required"); }
	public boolean resolutionsComplete() {
		return draft.teamColourConflicts().stream().allMatch(conflict -> {
			var decision = draft.teamColourDecisions().get(OrganisationDocumentValidator.normalizedKey(conflict.teamName()));
			return decision != null && decision.matches(conflict);
		});
	}
}

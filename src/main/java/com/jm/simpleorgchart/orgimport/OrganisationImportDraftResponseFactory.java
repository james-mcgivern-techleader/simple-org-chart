package com.jm.simpleorgchart.orgimport;

import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class OrganisationImportDraftResponseFactory {
	public OrganisationImportDraftResponse create(OrganisationImportDraftView view) {
		var draft = view.draft();
		return new OrganisationImportDraftResponse(draft.id(), OrganisationImportDraftEtag.from(draft),
				draft.existingEmailStrategy(), draft.snapshot().organisationRevision(), draft.issues(),
				draft.teamColourConflicts(), draft.teamColourDecisions().entrySet().stream()
						.sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList(),
				view.resolutionsComplete());
	}
}

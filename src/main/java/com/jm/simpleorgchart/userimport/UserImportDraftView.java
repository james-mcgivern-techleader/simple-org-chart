package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportDraftView(
		StoredUserImportDraft draft,
		UserImportDraftMappingPreview mappingPreview) {

	public UserImportDraftView {
		Objects.requireNonNull(draft, "Stored draft is required");
		Objects.requireNonNull(mappingPreview, "Mapping preview is required");
	}
}

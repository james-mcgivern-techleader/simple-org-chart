package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.Set;

public record UserImportDraftView(
		StoredUserImportDraft draft,
		UserImportDraftMappingPreview mappingPreview,
		Set<UserImportField> clearedMappings) {

	public UserImportDraftView {
		Objects.requireNonNull(draft, "Stored draft is required");
		Objects.requireNonNull(mappingPreview, "Mapping preview is required");
		clearedMappings = Set.copyOf(Objects.requireNonNull(clearedMappings, "Cleared mappings are required"));
	}

	public UserImportDraftView(
			StoredUserImportDraft draft,
			UserImportDraftMappingPreview mappingPreview) {
		this(draft, mappingPreview, Set.of());
	}
}

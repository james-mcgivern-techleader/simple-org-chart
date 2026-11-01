package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public sealed interface UserImportDraftPreviewResult
		permits UserImportDraftPreviewResult.Created, UserImportDraftPreviewResult.MappingRejected {

	record Created(UserImportPreviewView preview) implements UserImportDraftPreviewResult {

		public Created {
			Objects.requireNonNull(preview, "Created preview is required");
		}
	}

	record MappingRejected(UserImportDraftView draft) implements UserImportDraftPreviewResult {

		public MappingRejected {
			Objects.requireNonNull(draft, "Rejected draft is required");
		}
	}
}

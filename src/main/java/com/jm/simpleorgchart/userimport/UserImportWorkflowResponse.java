package com.jm.simpleorgchart.userimport;

public record UserImportWorkflowResponse(
		Kind kind,
		UserImportDraftResponse draft,
		UserImportPreviewResponse preview) {

	public static UserImportWorkflowResponse draft(UserImportDraftResponse draft) {
		return new UserImportWorkflowResponse(Kind.DRAFT, draft, null);
	}

	public static UserImportWorkflowResponse preview(UserImportPreviewResponse preview) {
		return new UserImportWorkflowResponse(Kind.PREVIEW, null, preview);
	}

	public enum Kind {
		DRAFT,
		PREVIEW
	}
}

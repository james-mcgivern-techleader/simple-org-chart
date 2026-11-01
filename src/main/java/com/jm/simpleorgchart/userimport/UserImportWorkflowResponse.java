package com.jm.simpleorgchart.userimport;

public record UserImportWorkflowResponse(Kind kind, UserImportDraftResponse draft) {

	public enum Kind {
		DRAFT
	}
}

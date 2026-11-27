package com.jm.simpleorgchart.importworkflow;

import com.fasterxml.jackson.annotation.JsonValue;

public enum ImportWorkflowKind {
	EMPTY,
	DRAFT,
	PREVIEW;

	@JsonValue
	public String value() {
		return name().toLowerCase();
	}
}

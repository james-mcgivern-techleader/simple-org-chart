package com.jm.simpleorgchart.importworkflow;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ImportWorkflowResponse<D, P>(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ImportWorkflowKind kind,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) D draft,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) P preview) {

	public static <D, P> ImportWorkflowResponse<D, P> empty() {
		return new ImportWorkflowResponse<>(ImportWorkflowKind.EMPTY, null, null);
	}

	public static <D, P> ImportWorkflowResponse<D, P> draft(D draft) {
		if (draft == null) {
			throw new NullPointerException("Draft is required");
		}
		return new ImportWorkflowResponse<>(ImportWorkflowKind.DRAFT, draft, null);
	}

	public static <D, P> ImportWorkflowResponse<D, P> preview(P preview) {
		if (preview == null) {
			throw new NullPointerException("Preview is required");
		}
		return new ImportWorkflowResponse<>(ImportWorkflowKind.PREVIEW, null, preview);
	}
}

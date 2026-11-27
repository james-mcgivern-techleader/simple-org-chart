package com.jm.simpleorgchart.importworkflow;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jm.simpleorgchart.api.ApiErrorPath;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ImportApiError<I, D, P>(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int status,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) I issues,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) ImportWorkflowResponse<D, P> workflow) {

	public ImportApiError {
		path = ApiErrorPath.sanitize(path);
	}

	public static ImportApiError<Void, Void, Void> basic(
			int status,
			String code,
			String message,
			String path) {
		return new ImportApiError<>(status, code, message, path, null, null);
	}
}

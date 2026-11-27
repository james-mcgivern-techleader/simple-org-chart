package com.jm.simpleorgchart.importworkflow;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jm.simpleorgchart.api.ApiErrorPath;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ImportApiError<I, D, P>(
		int status,
		String code,
		String message,
		String path,
		I issues,
		ImportWorkflowResponse<D, P> workflow) {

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

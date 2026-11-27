package com.jm.simpleorgchart.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiError")
public record ApiError(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int status,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path) {

	public ApiError {
		path = ApiErrorPath.sanitize(path);
	}
}

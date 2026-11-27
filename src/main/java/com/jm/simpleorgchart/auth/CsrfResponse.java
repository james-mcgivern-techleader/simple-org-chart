package com.jm.simpleorgchart.auth;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CsrfResponse")
public record CsrfResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String parameterName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String headerName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String token) {
}

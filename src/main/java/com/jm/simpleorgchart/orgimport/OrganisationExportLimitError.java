package com.jm.simpleorgchart.orgimport;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrganisationExportLimitError")
public record OrganisationExportLimitError(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int status,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int people,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int teams,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int jobRoles,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int positions) {
}

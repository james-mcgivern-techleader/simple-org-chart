package com.jm.simpleorgchart.orgimport;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrganisationExportError")
public record OrganisationExportError(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int status,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int incompleteProfiles) {
}

package com.jm.simpleorgchart.userimport;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportMappings")
public record UserImportMappings(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String fullNameTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String emailTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String jobRoleNameTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String managerEmailTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String teamNameTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierNameTemplate,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String isAdminColumn,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Boolean fixedIsAdmin) {

	public UserImportMappings(String fullNameTemplate, String emailTemplate, String jobRoleNameTemplate,
			String managerEmailTemplate, String teamNameTemplate, String supplierNameTemplate, String isAdminColumn) {
		this(fullNameTemplate, emailTemplate, jobRoleNameTemplate, managerEmailTemplate, teamNameTemplate,
				supplierNameTemplate, isAdminColumn, null);
	}
}

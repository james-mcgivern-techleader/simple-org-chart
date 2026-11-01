package com.jm.simpleorgchart.userimport;

public record UserImportMappings(
		String fullNameTemplate,
		String emailTemplate,
		String jobRoleNameTemplate,
		String managerEmailTemplate,
		String teamNameTemplate,
		String supplierNameTemplate,
		String isAdminColumn,
		Boolean fixedIsAdmin) {

	public UserImportMappings(String fullNameTemplate, String emailTemplate, String jobRoleNameTemplate,
			String managerEmailTemplate, String teamNameTemplate, String supplierNameTemplate, String isAdminColumn) {
		this(fullNameTemplate, emailTemplate, jobRoleNameTemplate, managerEmailTemplate, teamNameTemplate,
				supplierNameTemplate, isAdminColumn, null);
	}
}

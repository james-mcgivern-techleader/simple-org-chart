package com.jm.simpleorgchart.userimport;

public record UserImportRowValues(
		String fullName,
		String email,
		String managerEmail,
		String teamName,
		String jobRoleName,
		String supplierName,
		Boolean isAdmin) {
}

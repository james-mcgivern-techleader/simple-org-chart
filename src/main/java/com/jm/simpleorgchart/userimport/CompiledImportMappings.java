package com.jm.simpleorgchart.userimport;

record CompiledImportMappings(
		CompiledImportTemplate fullNameTemplate,
		CompiledImportTemplate emailTemplate,
		CompiledImportTemplate jobRoleNameTemplate,
		CompiledImportTemplate managerEmailTemplate,
		CompiledImportTemplate teamNameTemplate,
		CompiledImportTemplate supplierNameTemplate,
		CompiledAdministratorMapping administratorMapping) {

	int isAdminColumnIndex() {
		return administratorColumn().index();
	}

	String isAdminHeader() {
		return administratorColumn().header();
	}

	Integer isAdminSourceColumn() {
		return administratorColumn().sourceColumn();
	}

	private CompiledAdministratorMapping.Column administratorColumn() {
		return (CompiledAdministratorMapping.Column) administratorMapping;
	}
}

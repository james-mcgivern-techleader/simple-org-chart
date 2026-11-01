package com.jm.simpleorgchart.userimport;

record CompiledImportMappings(
		CompiledImportTemplate fullNameTemplate,
		CompiledImportTemplate emailTemplate,
		CompiledImportTemplate jobRoleNameTemplate,
		CompiledImportTemplate managerEmailTemplate,
		CompiledImportTemplate teamNameTemplate,
		CompiledImportTemplate supplierNameTemplate,
		CompiledAdministratorMapping administratorMapping) {
}

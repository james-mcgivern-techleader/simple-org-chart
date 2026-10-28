package com.jm.simpleorgchart.userimport;

import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserRole;

record ResolvedImportCandidate(
		long recordNumber,
		UUID existingUserId,
		String fullName,
		EmailAddress email,
		EmailAddress managerEmail,
		TeamImportReference team,
		JobRoleImportReference jobRole,
		String supplierName,
		Set<UserRole> roles) {

	ResolvedImportCandidate {
		roles = Set.copyOf(roles);
	}
}

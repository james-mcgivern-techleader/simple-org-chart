package com.jm.simpleorgchart.userimport;

import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserRole;

record ImportCandidate(
		long recordNumber,
		UUID existingUserId,
		String fullName,
		EmailAddress email,
		EmailAddress managerEmail,
		String teamName,
		String jobRoleName,
		String supplierName,
		Set<UserRole> roles) {

	ImportCandidate {
		roles = Set.copyOf(roles);
	}
}

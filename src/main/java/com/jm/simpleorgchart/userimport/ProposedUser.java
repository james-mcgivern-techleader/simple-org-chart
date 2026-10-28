package com.jm.simpleorgchart.userimport;

import java.util.Set;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

public record ProposedUser(
		UserImportReference reference,
		Long sourceRecord,
		String fullName,
		EmailAddress email,
		UserImportReference manager,
		TeamImportReference team,
		JobRoleImportReference jobRole,
		String supplierName,
		Set<UserRole> roles,
		UserOnboardingState onboardingState) {

	public ProposedUser {
		roles = Set.copyOf(roles);
		if (jobRole == null && !(reference instanceof UserImportReference.Existing
				&& sourceRecord == null && onboardingState == UserOnboardingState.PROVISIONED)) {
			throw new IllegalArgumentException("Only retained provisioned users may lack a job role");
		}
	}
}

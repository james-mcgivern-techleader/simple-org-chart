package com.jm.simpleorgchart.userimport;

import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

public record ImportUserSnapshot(
		UUID id,
		String fullName,
		EmailAddress email,
		UUID managerId,
		UUID teamId,
		UUID jobRoleId,
		String supplierName,
		Set<UserRole> roles,
		UserOnboardingState onboardingState) {

	public ImportUserSnapshot {
		if (roles == null || roles.stream().anyMatch(role -> role == null)) {
			throw new IllegalArgumentException("User roles are required");
		}
		roles = Set.copyOf(roles);
	}
}

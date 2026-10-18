package com.jm.simpleorgchart.user;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserRequest(
		@NotBlank @Size(max = 200) String fullName,
		@NotBlank String email,
		UUID managerId,
		UUID teamId,
		@Size(max = 200) String jobRole,
		@NotEmpty List<@NotNull UserRole> roles) {

	UserCommand toCommand() {
		if (roles == null || roles.isEmpty()) {
			throw new IllegalArgumentException("User roles must be non-empty, unique, and include USER");
		}
		List<UserRole> copiedRoles = new java.util.ArrayList<>(roles);
		if (copiedRoles.contains(null) || !copiedRoles.contains(UserRole.USER)
				|| new HashSet<>(copiedRoles).size() != copiedRoles.size()) {
			throw new IllegalArgumentException("User roles must be non-empty, unique, and include USER");
		}
		return new UserCommand(fullName, email, managerId, teamId, jobRole, Set.copyOf(copiedRoles));
	}
}

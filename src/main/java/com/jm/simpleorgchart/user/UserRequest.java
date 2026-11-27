package com.jm.simpleorgchart.user;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserRequest")
public record UserRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank String email,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID positionId,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) @Size(max = 200) String supplierName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotEmpty List<@NotNull UserRole> roles) {

	public UserRequest { supplierName = SupplierNames.normalize(supplierName); }

	UserCommand toCommand() {
		if (roles == null || roles.isEmpty()) {
			throw new IllegalArgumentException("User roles must be non-empty, unique, and include USER");
		}
		List<UserRole> copiedRoles = new java.util.ArrayList<>(roles);
		if (copiedRoles.contains(null) || !copiedRoles.contains(UserRole.USER)
				|| new HashSet<>(copiedRoles).size() != copiedRoles.size()) {
			throw new IllegalArgumentException("User roles must be non-empty, unique, and include USER");
		}
		return new UserCommand(fullName, email, positionId, supplierName, Set.copyOf(copiedRoles));
	}
}

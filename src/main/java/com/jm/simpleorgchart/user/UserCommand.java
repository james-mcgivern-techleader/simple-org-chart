package com.jm.simpleorgchart.user;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record UserCommand(
		String fullName,
		String email,
		UUID positionId,
		String supplierName,
		Set<UserRole> roles) {

	public UserCommand {
		Objects.requireNonNull(positionId, "Position is required");
	}

	public UserCommand(String fullName, String email, UUID positionId, Set<UserRole> roles) {
		this(fullName, email, positionId, null, roles);
	}

}

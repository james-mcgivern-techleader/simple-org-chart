package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;

public record UserRequest(
		@NotBlank String fullName,
		@NotBlank String email,
		UUID managerId,
		UUID teamId,
		@NotBlank String role) {

	UserCommand toCommand() {
		return new UserCommand(fullName, email, managerId, teamId, role);
	}
}

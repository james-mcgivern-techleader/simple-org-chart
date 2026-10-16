package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserRequest(
		@NotBlank @Size(max = 200) String fullName,
		@NotBlank String email,
		UUID managerId,
		UUID teamId,
		@NotBlank @Size(max = 200) String role) {

	UserCommand toCommand() {
		return new UserCommand(fullName, email, managerId, teamId, role);
	}
}

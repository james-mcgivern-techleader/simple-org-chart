package com.jm.simpleorgchart.auth;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.setup.SetupResponse;
import com.jm.simpleorgchart.setup.SetupStatus;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "SessionResponse")
public record SessionResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean authenticated,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) SessionUser user,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) SetupResponse setup,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) Boolean profileComplete) {

	public static SessionResponse anonymous() {
		return new SessionResponse(false, null, null, null);
	}

	public static SessionResponse authenticated(User user) {
		return authenticated(user, java.util.Optional.empty());
	}

	public static SessionResponse authenticated(User user, java.util.Optional<SetupStatus> setup) {
		return new SessionResponse(true, new SessionUser(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getRoles().stream().map(Enum::name).sorted().toList()),
				setup.map(SetupResponse::from).orElse(null),
				user.isProfileComplete());
	}

	@Schema(name = "SessionUser")
	public record SessionUser(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
			@ArraySchema(schema = @Schema(implementation = com.jm.simpleorgchart.user.UserRole.class))
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> roles) {
	}
}

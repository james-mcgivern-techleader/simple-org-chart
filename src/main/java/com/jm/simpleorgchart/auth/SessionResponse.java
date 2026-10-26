package com.jm.simpleorgchart.auth;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.setup.SetupResponse;
import com.jm.simpleorgchart.setup.SetupStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionResponse(boolean authenticated, SessionUser user, SetupResponse setup, Boolean profileComplete) {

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

	public record SessionUser(UUID id, String fullName, String email, List<String> roles) {
	}
}

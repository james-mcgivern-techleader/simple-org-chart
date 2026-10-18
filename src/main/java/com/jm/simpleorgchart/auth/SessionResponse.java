package com.jm.simpleorgchart.auth;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.jm.simpleorgchart.user.User;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionResponse(boolean authenticated, SessionUser user) {

	public static SessionResponse anonymous() {
		return new SessionResponse(false, null);
	}

	public static SessionResponse authenticated(User user) {
		return new SessionResponse(true, new SessionUser(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getRoles().stream().map(Enum::name).sorted().toList()));
	}

	public record SessionUser(UUID id, String fullName, String email, List<String> roles) {
	}
}

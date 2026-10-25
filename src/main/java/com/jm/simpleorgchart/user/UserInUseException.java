package com.jm.simpleorgchart.user;

import java.util.UUID;

public class UserInUseException extends RuntimeException {

	public UserInUseException(UUID id) {
		super("User " + id + " manages one or more users");
	}
}

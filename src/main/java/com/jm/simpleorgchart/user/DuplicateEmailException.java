package com.jm.simpleorgchart.user;

public class DuplicateEmailException extends RuntimeException {

	public DuplicateEmailException(EmailAddress email) {
		super("Email address is already in use: " + email.value());
	}
}

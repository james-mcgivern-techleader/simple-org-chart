package com.jm.simpleorgchart.userimport;

public final class UserImportIdempotencyKeyReusedException extends RuntimeException {

	public UserImportIdempotencyKeyReusedException() {
		super("User import idempotency key has already been used");
	}
}

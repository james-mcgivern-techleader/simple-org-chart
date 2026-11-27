package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

public final class UserImportIdempotencyKeyReusedException extends RuntimeException {

	public UserImportIdempotencyKeyReusedException() {
		super("User import idempotency key has already been used");
	}
}

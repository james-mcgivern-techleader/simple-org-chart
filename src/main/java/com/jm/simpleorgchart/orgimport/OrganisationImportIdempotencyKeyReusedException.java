package com.jm.simpleorgchart.orgimport;

public final class OrganisationImportIdempotencyKeyReusedException extends RuntimeException {

	public OrganisationImportIdempotencyKeyReusedException() {
		super("Organisation import idempotency key has already been used");
	}
}

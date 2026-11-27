package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

public final class OrganisationImportIdempotencyKeyReusedException extends RuntimeException {

	public OrganisationImportIdempotencyKeyReusedException() {
		super("Organisation import idempotency key has already been used");
	}
}

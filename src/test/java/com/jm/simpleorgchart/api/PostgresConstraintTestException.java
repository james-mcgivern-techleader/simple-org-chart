package com.jm.simpleorgchart.api;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

public final class PostgresConstraintTestException {

	private PostgresConstraintTestException() {
	}

	public static DataIntegrityViolationException violation(String constraintName) {
		String fields = "SERROR\0C23505\0Mduplicate key\0n" + constraintName + "\0\0";
		return new DataIntegrityViolationException(
				"Database write failed",
				new PSQLException(new ServerErrorMessage(fields)));
	}
}

package com.jm.simpleorgchart.userimport;

public final class InvalidUserImportProposalException extends RuntimeException {

	public InvalidUserImportProposalException() {
		super("User import proposal is invalid");
	}
}

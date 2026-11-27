package com.jm.simpleorgchart.importworkflow;

public interface ImportConfirmationAudit<RESULT> {

	long start();

	void success(ImportConfirmationOutcome<RESULT> outcome, long startedAt);

	void failure(ImportProtocolFailure failure, long startedAt);
}

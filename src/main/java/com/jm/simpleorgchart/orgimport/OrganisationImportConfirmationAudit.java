package com.jm.simpleorgchart.orgimport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationAudit;
import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;

final class OrganisationImportConfirmationAudit {

	private static final Logger LOGGER = LoggerFactory.getLogger(OrganisationImportConfirmationService.class);

	enum Failure {
		FAILED("failed"), PRECONDITION_FAILED("precondition_failed"), IDEMPOTENCY_CONFLICT("idempotency_conflict");

		private final String code;

		Failure(String code) {
			this.code = code;
		}
	}

	private OrganisationImportConfirmationAudit() {
	}

	static ImportConfirmationAudit<OrganisationImportConfirmationResult> adapter() {
		return new Adapter();
	}

	static void success(ImportConfirmationOutcome<OrganisationImportConfirmationResult> outcome) {
		var result = outcome.result();
		LOGGER.info("operation=organisation_import_confirmation outcome={} createdPeople={} updatedPeople={} "
				+ "createdTeams={} recolouredTeams={} createdJobRoles={} createdPositions={} updatedPositions={} vacantPositions={}",
				outcome.applied() ? "applied" : "replayed", result.createdPeople(), result.updatedPeople(),
				result.createdTeams(), result.recolouredTeams(), result.createdJobRoles(), result.createdPositions(),
				result.updatedPositions(), result.vacantPositions());
	}

	static void failure(Failure outcome) {
		LOGGER.info("operation=organisation_import_confirmation outcome={}", outcome.code);
	}

	private static final class Adapter implements ImportConfirmationAudit<OrganisationImportConfirmationResult> {

		@Override
		public long start() {
			return 0;
		}

		@Override
		public void success(ImportConfirmationOutcome<OrganisationImportConfirmationResult> outcome, long startedAt) {
			OrganisationImportConfirmationAudit.success(outcome);
		}

		@Override
		public void failure(ImportProtocolFailure failure, long startedAt) {
			Failure outcome = switch (failure) {
				case PRECONDITION_FAILED -> Failure.PRECONDITION_FAILED;
				case IDEMPOTENCY_KEY_REUSED -> Failure.IDEMPOTENCY_CONFLICT;
				default -> Failure.FAILED;
			};
			OrganisationImportConfirmationAudit.failure(outcome);
		}
	}
}

package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

	static void success(ImportConfirmationOutcome<OrganisationImportConfirmationResult> outcome) {
		var result = outcome.result();
		LOGGER.info("operation=organisation_import_confirmation outcome={} createdPeople={} updatedPeople={} "
				+ "createdTeams={} recolouredTeams={} createdJobRoles={} createdPositions={} updatedPositions={} vacantPositions={}",
				outcome.applied() ? "applied" : "replayed", result.createdPeople(), result.updatedPeople(),
				result.createdTeams(), result.recolouredTeams(), result.createdJobRoles(), result.createdPositions(), result.updatedPositions(), result.vacantPositions());
	}

	static void failure(Failure outcome) {
		LOGGER.info("operation=organisation_import_confirmation outcome={}", outcome.code);
	}
}

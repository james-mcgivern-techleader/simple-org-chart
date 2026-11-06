package com.jm.simpleorgchart.orgimport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Logs only privacy-reviewed aggregate organisation import/export facts. */
public final class OrganisationDataAudit {

	private static final Logger LOGGER = LoggerFactory.getLogger(OrganisationDataAudit.class);

	private OrganisationDataAudit() {
	}

	public static void logExport(
			String outcome,
			String issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		log("organisation_export", outcome, issueCode, people, teams, jobRoles, elapsedMillis);
	}

	public static void logImport(
			String outcome,
			String issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		log("organisation_import", outcome, issueCode, people, teams, jobRoles, elapsedMillis);
	}

	private static void log(
			String operation,
			String outcome,
			String issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		if (people < 0 || teams < 0 || jobRoles < 0 || elapsedMillis < 0) {
			throw new IllegalArgumentException("Organisation audit counts and duration must not be negative");
		}
		LOGGER.info("operation={} outcome={} issueCode={} people={} teams={} jobRoles={} elapsedMs={}",
				operation, outcome, issueCode, people, teams, jobRoles, elapsedMillis);
	}
}

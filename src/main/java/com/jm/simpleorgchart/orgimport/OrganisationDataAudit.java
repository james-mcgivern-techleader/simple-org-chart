package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Logs only privacy-reviewed aggregate organisation import/export facts. */
public final class OrganisationDataAudit {

	public enum Outcome {
		COMPLETED("completed"),
		REJECTED("rejected"),
		FAILED("failed");

		private final String logValue;

		Outcome(String logValue) {
			this.logValue = logValue;
		}
	}

	public enum IssueCode {
		NONE,
		UNKNOWN_PROPERTY,
		ORGANISATION_EXPORT_INCOMPLETE_PROFILES,
		SERIALIZATION_FAILED
	}

	private static final Logger LOGGER = LoggerFactory.getLogger(OrganisationDataAudit.class);

	private OrganisationDataAudit() {
	}

	public static void logExport(
			Outcome outcome,
			IssueCode issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		log("organisation_export", outcome, issueCode, people, teams, jobRoles, elapsedMillis);
	}

	public static void logImport(
			Outcome outcome,
			IssueCode issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		log("organisation_import", outcome, issueCode, people, teams, jobRoles, elapsedMillis);
	}

	private static void log(
			String operation,
			Outcome outcome,
			IssueCode issueCode,
			int people,
			int teams,
			int jobRoles,
			long elapsedMillis) {
		if (people < 0 || teams < 0 || jobRoles < 0 || elapsedMillis < 0) {
			throw new IllegalArgumentException("Organisation audit counts and duration must not be negative");
		}
		LOGGER.info("operation={} outcome={} issueCode={} people={} teams={} jobRoles={} elapsedMs={}",
				operation, Objects.requireNonNull(outcome, "Audit outcome is required").logValue,
				Objects.requireNonNull(issueCode, "Audit issue code is required").name(), people, teams, jobRoles,
				elapsedMillis);
	}
}

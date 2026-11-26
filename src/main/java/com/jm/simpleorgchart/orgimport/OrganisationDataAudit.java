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
		ORGANISATION_EXPORT_LIMIT_EXCEEDED,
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
			int positions,
			long elapsedMillis) {
		if (people < 0 || teams < 0 || jobRoles < 0 || positions < 0 || elapsedMillis < 0) {
			throw new IllegalArgumentException("Organisation audit counts and duration must not be negative");
		}
		LOGGER.info("operation=organisation_export outcome={} issueCode={} people={} teams={} jobRoles={} positions={} elapsedMs={}",
				Objects.requireNonNull(outcome).logValue, Objects.requireNonNull(issueCode).name(), people, teams, jobRoles,
				positions, elapsedMillis);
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

	public static void logUpload(Outcome outcome, java.util.List<OrganisationImportIssue> issues,
			int people, int teams, int jobRoles) {
		LOGGER.info("operation=organisation_import_upload outcome={} people={} teams={} jobRoles={} issues={}",
				Objects.requireNonNull(outcome).logValue, people, teams, jobRoles, issues.size());
		issues.stream().map(OrganisationImportIssue::code).distinct().sorted().forEach(code ->
				LOGGER.info("operation=organisation_import_upload issueCode={} count={}", code.name(),
						issues.stream().filter(issue -> issue.code() == code).count()));
	}

	public static void logColourDecisions(int keepCurrent, int useImported) {
		if (keepCurrent < 0 || useImported < 0) throw new IllegalArgumentException("Decision counts must not be negative");
		LOGGER.info("operation=organisation_import_resolutions outcome=completed keepCurrent={} useImported={}", keepCurrent, useImported);
	}

	public enum WorkflowKind { DRAFT, PREVIEW }

	public static void logStale() {
		LOGGER.info("operation=organisation_import_stale outcome=completed count=1");
	}

	public static void logRevalidation(WorkflowKind kind, int decisionsRemoved, int people, int teams, int jobRoles) {
		if (decisionsRemoved < 0 || people < 0 || teams < 0 || jobRoles < 0) throw new IllegalArgumentException("Audit counts must not be negative");
		LOGGER.info("operation=organisation_import_revalidation outcome=completed kind={} decisionsRemoved={} people={} teams={} jobRoles={}",
				Objects.requireNonNull(kind).name(), decisionsRemoved, people, teams, jobRoles);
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

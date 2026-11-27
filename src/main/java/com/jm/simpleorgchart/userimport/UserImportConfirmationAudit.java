package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;

import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class UserImportConfirmationAudit {

	private static final String SERVICE_INVOKED_ATTRIBUTE =
			UserImportConfirmationAudit.class.getName() + ".serviceInvoked";
	private static final Logger LOGGER = LoggerFactory.getLogger(UserImportConfirmationService.class);

	private UserImportConfirmationAudit() {
	}

	static long start() {
		return System.nanoTime();
	}

	static void markServiceInvoked(HttpServletRequest request) {
		request.setAttribute(SERVICE_INVOKED_ATTRIBUTE, Boolean.TRUE);
	}

	static boolean serviceWasInvoked(HttpServletRequest request) {
		return Boolean.TRUE.equals(request.getAttribute(SERVICE_INVOKED_ATTRIBUTE));
	}

	static void logSuccess(ImportConfirmationOutcome<UserImportConfirmationResult> outcome, long startedAt) {
		UserImportConfirmationResult result = outcome.result();
		boolean changed = result.createdUsers() > 0
				|| result.updatedUsers() > 0
				|| result.createdJobRoles() > 0
				|| result.createdTeams() > 0;
		LOGGER.info(
				"operation=user_import_confirmation outcome={} createdUsers={} updatedUsers={} "
						+ "createdJobRoles={} createdTeams={} changed={} elapsedMs={}",
				outcome.applied() ? "applied" : "replayed",
				result.createdUsers(),
				result.updatedUsers(),
				result.createdJobRoles(),
				result.createdTeams(),
				changed,
				elapsedMillis(startedAt));
	}

	static void logFailure(String outcome, long startedAt) {
		LOGGER.info("operation=user_import_confirmation outcome={} elapsedMs={}",
				outcome, elapsedMillis(startedAt));
	}

	private static long elapsedMillis(long startedAt) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
	}
}

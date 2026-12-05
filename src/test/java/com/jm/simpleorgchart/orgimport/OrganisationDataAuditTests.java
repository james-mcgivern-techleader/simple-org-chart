package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class OrganisationDataAuditTests {

	@Test
	void logsOnlyOutcomeIssueCodeDurationAndAggregateCounts() {
		try (AuditLogCapture capture = new AuditLogCapture()) {
			OrganisationDataAudit.logExport(OrganisationDataAudit.Outcome.COMPLETED,
					OrganisationDataAudit.IssueCode.NONE, 3, 2, 4, 5, 7L);
			OrganisationDataAudit.logImport(OrganisationDataAudit.Outcome.REJECTED,
					OrganisationDataAudit.IssueCode.UNKNOWN_PROPERTY, 0, 1, 2, 9L);

			assertThat(capture.messages()).containsExactly(
					"operation=organisation_export outcome=completed issueCode=NONE people=3 teams=2 jobRoles=4 positions=5 elapsedMs=7",
					"operation=organisation_import outcome=rejected issueCode=UNKNOWN_PROPERTY people=0 teams=1 jobRoles=2 elapsedMs=9");
		}
	}

	@Test
	void exposesNoStringEscapeHatchForAuditValues() {
		assertThat(OrganisationDataAudit.class.getDeclaredMethods())
				.filteredOn(method -> Modifier.isPublic(method.getModifiers()))
				.allSatisfy(method -> assertThat(method.getParameterTypes()).doesNotContain(String.class));
	}

	private static final class AuditLogCapture implements AutoCloseable {
		private final Logger logger = (Logger) LoggerFactory.getLogger(OrganisationDataAudit.class);
		private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

		private AuditLogCapture() {
			appender.start();
			logger.addAppender(appender);
		}

		private List<String> messages() {
			return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
		}

		@Override
		public void close() {
			logger.detachAppender(appender);
			appender.stop();
		}
	}
}

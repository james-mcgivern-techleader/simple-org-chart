package com.jm.simpleorgchart.mcp;

import static com.jm.simpleorgchart.mcp.McpToolCatalogTests.MAPPER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class McpNonDisclosureTests {

	@AfterEach
	void clearContext() { SecurityContextHolder.clearContext(); }

	@Test
	void everySuccessfulDtoAndEverySchemaExcludeUnapprovedApplicationFields() {
		var f = McpToolCatalogTests.fixture();
		for (var tool : f.tools) {
			String schema = MAPPER.writeValueAsString(List.of(tool.tool().inputSchema(), tool.tool().outputSchema()));
			assertNoPrivateFields(schema);
			String result = MAPPER.writeValueAsString(f.call(tool.tool().name(), McpToolCatalogTests.arguments(tool.tool().name())));
			assertNoPrivateFields(result);
		}
		for (var dto : List.of(McpToolCatalogTests.PERSON, McpToolCatalogTests.ROOT, McpToolCatalogTests.MANAGER,
				McpToolCatalogTests.TEAM, McpToolCatalogTests.ROLE, new McpTeamSizeView(McpToolCatalogTests.TEAM, 0),
				new McpPage<>(List.of(McpToolCatalogTests.PERSON), false, null))) {
			assertNoPrivateFields(MAPPER.writeValueAsString(dto));
		}
	}

	@Test
	void everyHandlerAuditsSuccessDomainFailureAndUnexpectedFailureWithoutSensitiveData() {
		Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
		ListAppender<ILoggingEvent> logs = new ListAppender<>();
		logs.start();
		root.addAppender(logs);
		try {
			var f = McpToolCatalogTests.fixture();
			for (String name : McpToolCatalogTests.NAMES) {
				when(f.setup.isComplete()).thenReturn(true);
				assertThat(f.call(name, McpToolCatalogTests.arguments(name)).isError()).isFalse();
				when(f.setup.isComplete()).thenReturn(false);
				McpToolCatalogTests.assertError(f.call(name, McpToolCatalogTests.arguments(name)), "INSTALLATION_NOT_READY");
				when(f.setup.isComplete()).thenThrow(new IllegalStateException("SQL secret-config database.internal raw-token sha256:token-digest Person Example person@example.com 50000000-0000-0000-0000-000000000002"));
				McpToolCatalogTests.assertError(f.call(name, McpToolCatalogTests.arguments(name)), "INTERNAL_ERROR");
				org.mockito.Mockito.reset(f.setup);
			}
			when(f.setup.isComplete()).thenReturn(true);
			McpToolCatalogTests.assertError(f.call("search_people_by_name", Map.of("query", "private-search", "cursor", "private-cursor")), "INVALID_CURSOR");
			assertThat(logs.list).hasSize(31);
			for (var event : logs.list) {
				assertThat(event.getLoggerName()).isEqualTo(McpAuditLogger.class.getName());
				assertThat(event.getThrowableProxy()).isNull();
				String json = event.getFormattedMessage();
				var metadata = MAPPER.readTree(json);
				assertThat(metadata.propertyNames()).isSubsetOf("timestamp", "correlationId", "clientId", "tool", "outcome", "durationMs", "resultCount");
				assertThat(json).doesNotContain("arguments", "private-search", "private-cursor", "Person Example", "person@example.com",
						"Supplier Example", "Platform", "Engineer", "Manager Example", "manager@example.com",
						McpToolCatalogTests.PERSON_ID, McpToolCatalogTests.TEAM_ID, "raw-bearer-token", "raw-token", "sha256:",
						"50000000-0000-0000-0000-000000000002", "token-digest", "SQL", "secret-config", "database.internal", "IllegalStateException", "directReportCount", "hasMore", "nextCursor");
			}
		}
		finally {
			root.detachAppender(logs);
			logs.stop();
		}
	}

	private static void assertNoPrivateFields(String json) {
		assertThat(json).doesNotContain("\"roles\"", "\"USER\"", "\"ADMIN\"", "administrator", "authentication", "session",
				"\"position\"", "positionId", "managerPositionId", "org_position", "position_id", "setupOwner", "setup-owner", "importState", "importPreview", "tokenDigest", "accessToken");
	}
}

package com.jm.simpleorgchart.mcp;

import static com.jm.simpleorgchart.mcp.McpToolCatalogTests.CORRELATION;
import static com.jm.simpleorgchart.mcp.McpToolCatalogTests.MAPPER;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class McpToolExecutorTests {

	private final Logger logger = (Logger) LoggerFactory.getLogger(McpAuditLogger.class);
	private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
	private final AtomicInteger correlations = new AtomicInteger();
	private final McpToolResultFactory results = new McpToolResultFactory(MAPPER);
	private final McpToolExecutor executor = new McpToolExecutor(results, new McpAuditLogger(MAPPER), new TickingClock(),
			() -> { correlations.incrementAndGet(); return CORRELATION; });

	@BeforeEach
	void captureLogsAndAuthenticate() {
		logs.start();
		logger.addAppender(logs);
		McpToolCatalogTests.authenticate();
	}

	@AfterEach
	void cleanUp() {
		logger.detachAppender(logs);
		logs.stop();
		SecurityContextHolder.clearContext();
	}

	@Test
	void successfulInvocationUsesOneCorrelationAndAuditsOnlyMatchedIdentityAndMetadata() {
		CallToolResult result = executor.execute("get_team_size", () -> new McpTeamSizeView(McpToolCatalogTests.TEAM, 7),
				ignored -> 1, results::success);
		assertThat(result.isError()).isFalse();
		assertThat(correlations.get()).isEqualTo(1);
		assertThat(logs.list).hasSize(1);
		var event = MAPPER.readTree(logs.list.getFirst().getFormattedMessage());
		assertThat(event.propertyNames()).containsExactlyInAnyOrder("timestamp", "correlationId", "clientId", "tool", "outcome", "durationMs", "resultCount");
		assertThat(event.get("timestamp").asString()).isEqualTo("2026-11-20T10:00:00Z");
		assertThat(event.get("correlationId").asString()).isEqualTo(CORRELATION);
		assertThat(event.get("clientId").asString()).isEqualTo("test-client");
		assertThat(event.get("tool").asString()).isEqualTo("get_team_size");
		assertThat(event.get("outcome").asString()).isEqualTo("SUCCESS");
		assertThat(event.get("durationMs").longValue()).isEqualTo(12);
		assertThat(event.get("resultCount").intValue()).isEqualTo(1);
		assertThat(logs.list.getFirst().getThrowableProxy()).isNull();
	}

	@ParameterizedTest
	@EnumSource(McpErrorCode.class)
	void allEightDomainFailuresPreserveOnlyTheStableSafeContract(McpErrorCode code) {
		CallToolResult result = executor.execute("get_person_by_id", () -> { throw new McpToolException(code); },
				ignored -> 1, results::success);
		McpToolCatalogTests.assertError(result, code.name());
		assertThat(MAPPER.valueToTree(result.structuredContent()).get("message").asString()).isEqualTo(code.message());
		assertThat(MAPPER.readTree(((TextContent) result.content().getFirst()).text()))
				.isEqualTo(MAPPER.valueToTree(result.structuredContent()));
		assertFailureAudit(code.name());
	}

	@Test
	void unexpectedInvocationAndSerializationFailuresHaveTheSameGenericSafeError() {
		String sensitive = "SQL SELECT secret FROM people on db.internal token=raw-bearer-token Person Example person@example.com";
		CallToolResult invocation = executor.execute("get_person_by_id", () -> { throw new IllegalStateException(sensitive); },
				ignored -> 1, results::success);
		CallToolResult serialization = executor.execute("get_person_by_id", () -> "value", ignored -> 1,
				ignored -> { throw new IllegalArgumentException(sensitive); });
		for (CallToolResult result : List.of(invocation, serialization)) {
			McpToolCatalogTests.assertError(result, "INTERNAL_ERROR");
			assertThat(MAPPER.valueToTree(result.structuredContent()).get("message").asString())
					.isEqualTo("The tool could not be completed.");
			assertThat(MAPPER.writeValueAsString(result)).doesNotContain(sensitive, "IllegalStateException", "IllegalArgumentException", "db.internal");
		}
		assertThat(correlations.get()).isEqualTo(2);
		assertThat(logs.list).hasSize(2);
		for (var event : logs.list) {
			assertThat(event.getThrowableProxy()).isNull();
			assertThat(event.getFormattedMessage()).doesNotContain(sensitive, "SQL", "Person Example", "person@example.com");
			assertThat(MAPPER.readTree(event.getFormattedMessage()).get("outcome").asString()).isEqualTo("INTERNAL_ERROR");
		}
	}

	@Test
	void resultCountFailureIsSafeAndAudited() {
		AtomicInteger countCalls = new AtomicInteger();
		String sensitive = "SQL SELECT secret FROM people on db.internal token=raw-bearer-token Person Example person@example.com";
		CallToolResult result = executor.execute("get_person_by_id", () -> McpToolCatalogTests.PERSON, ignored -> {
			countCalls.incrementAndGet();
			throw new IllegalStateException(sensitive);
		}, results::success);

		assertThat(countCalls.get()).isEqualTo(1);
		McpToolCatalogTests.assertError(result, "INTERNAL_ERROR");
		assertThat(MAPPER.valueToTree(result.structuredContent()).get("message").asString())
				.isEqualTo("The tool could not be completed.");
		assertThat(MAPPER.writeValueAsString(result)).doesNotContain(sensitive, "IllegalStateException", "db.internal");
		assertFailureAudit("INTERNAL_ERROR");
		assertThat(logs.list.getFirst().getFormattedMessage()).doesNotContain(sensitive, "SQL", "Person Example", "person@example.com");
	}

	@Test
	void unauthenticatedOrNonMcpPrincipalsCannotInvokeTheDirectory() {
		AtomicInteger calls = new AtomicInteger();
		SecurityContextHolder.clearContext();
		McpToolCatalogTests.assertError(executor.execute("get_person_by_id", calls::incrementAndGet, null, results::success), "INTERNAL_ERROR");
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated("browser-user", null, List.of()));
		McpToolCatalogTests.assertError(executor.execute("get_person_by_id", calls::incrementAndGet, null, results::success), "INTERNAL_ERROR");
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.unauthenticated(new McpClientPrincipal("untrusted-client"), null));
		McpToolCatalogTests.assertError(executor.execute("get_person_by_id", calls::incrementAndGet, null, results::success), "INTERNAL_ERROR");
		assertThat(calls.get()).isZero();
		assertThat(logs.list).allSatisfy(event -> assertThat(event.getFormattedMessage()).doesNotContain("browser-user", "untrusted-client"));
	}

	@Test
	void resultCountsAreOptionalAndFactoryPreservesNullsAndOmittedContinuation() {
		CallToolResult result = executor.execute("get_team_size", () -> Map.of("size", 0), null, results::success);
		assertThat(result.isError()).isFalse();
		assertThat(MAPPER.readTree(logs.list.getFirst().getFormattedMessage()).has("resultCount")).isFalse();
		var incomplete = MAPPER.valueToTree(results.success(McpToolCatalogTests.ROOT).structuredContent());
		assertThat(incomplete.get("supplierName").isNull()).isTrue();
		assertThat(incomplete.get("manager").isNull()).isTrue();
		var page = MAPPER.valueToTree(results.success(new McpPage<>(List.of(), false, null)).structuredContent());
		assertThat(page.propertyNames()).containsExactlyInAnyOrder("items", "hasMore");
		var next = MAPPER.valueToTree(results.success(new McpPage<>(List.of(McpToolCatalogTests.PERSON), true, "opaque-next")).structuredContent());
		assertThat(next.get("nextCursor").asString()).isEqualTo("opaque-next");
	}

	@Test
	void textTableRetainsCsvDelimitersQuotesNewlinesAndDistinguishesNullFromEmpty() {
		McpPersonView source = McpToolCatalogTests.PERSON;
		McpPersonView unusual = new McpPersonView(source.id(), "Ada, \"Lovelace\"\nSecond line", source.email(), "",
				source.team(), source.jobRole(), source.manager(), source.directReportCount());
		CallToolResult result = results.success(new McpPage<>(List.of(unusual, McpToolCatalogTests.ROOT), true, "cursor"));
		McpTextAssertions.assertEquivalent(MAPPER.readTree(((TextContent) result.content().getFirst()).text()),
				MAPPER.valueToTree(result.structuredContent()));
	}

	@Test
	void managedMcpWireMapperPreservesExplicitNullProfileFields() {
		var wireMapper = new org.springframework.ai.mcp.server.common.autoconfigure.McpServerJsonMapperAutoConfiguration().mcpServerJsonMapper();
		for (Object value : List.of(McpToolCatalogTests.ROOT, new McpPage<>(List.of(McpToolCatalogTests.ROOT), false, null))) {
			CallToolResult result = results.success(value);
			var wire = wireMapper.readTree(wireMapper.writeValueAsString(result));
			var facts = wire.get("structuredContent");
			var person = facts.has("items") ? facts.get("items").get(0) : facts;
			for (String field : List.of("supplierName", "team", "jobRole", "manager")) {
				assertThat(person.has(field)).as("wire keeps %s", field).isTrue();
				assertThat(person.get(field).isNull()).isTrue();
			}
			McpTextAssertions.assertEquivalent(wireMapper.readTree(((TextContent) result.content().getFirst()).text()), facts);
		}
	}

	private void assertFailureAudit(String outcome) {
		assertThat(correlations.get()).isEqualTo(1);
		assertThat(logs.list).hasSize(1);
		assertThat(logs.list.getFirst().getThrowableProxy()).isNull();
		var event = MAPPER.readTree(logs.list.getFirst().getFormattedMessage());
		assertThat(event.propertyNames()).containsExactlyInAnyOrder("timestamp", "correlationId", "clientId", "tool", "outcome", "durationMs");
		assertThat(event.get("outcome").asString()).isEqualTo(outcome);
		assertThat(event.get("correlationId").asString()).isEqualTo(CORRELATION);
		assertThat(event.get("clientId").asString()).isEqualTo("test-client");
		assertThat(event.get("durationMs").longValue()).isEqualTo(12);
	}

	private static final class TickingClock extends Clock {
		private int reads;
		@Override public ZoneId getZone() { return ZoneOffset.UTC; }
		@Override public Clock withZone(ZoneId zone) { return this; }
		@Override public Instant instant() { return Instant.parse("2026-11-20T10:00:00Z").plusMillis(12L * reads++); }
	}
}

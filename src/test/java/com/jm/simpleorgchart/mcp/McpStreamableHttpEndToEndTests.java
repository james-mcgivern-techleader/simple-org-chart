package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.TeamService;

class McpStreamableHttpEndToEndTests extends McpHttpTestSupport {

	@Autowired JobRoleService jobRoles;
	@Autowired TeamService teams;
	@MockitoSpyBean McpDirectoryRepositoryImpl repository;

	@Test
	void everyOfficialClientRequestIsAuthenticatedAndEveryWireResponseIsNoStore() {
		List<McpRecordingHttpClient.Exchange> exchanges = new CopyOnWriteArrayList<>();
		AtomicReference<String> credential = new AtomicReference<>(TOKEN);
		var transport = HttpClientStreamableHttpTransport.builder(baseUrl()).endpoint("/mcp")
				.clientBuilder(new McpRecordingHttpClient.Builder(exchanges))
				.httpRequestCustomizer((builder, method, uri, body, context) -> {
					if (credential.get() != null) builder.setHeader("Authorization", "Bearer " + credential.get());
				}).build();
		try (var client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build()) {
			client.initialize();
			assertThat(client.listTools().tools()).hasSize(10);
			assertAllTools(client);
			assertThat(exchanges).allSatisfy(exchange -> {
				assertThat(exchange.authorized()).isTrue();
				assertThat(exchange.path()).isEqualTo("/mcp");
				assertThat(exchange.status()).isBetween(200, 299);
				assertThat(exchange.responseHeaders().firstValue("Cache-Control")).contains("no-store");
				assertThat(exchange.responseHeaders().firstValue("Set-Cookie")).isEmpty();
			});
			assertThat(exchanges).anySatisfy(exchange -> {
				assertThat(exchange.method()).isEqualTo("POST");
				assertThat(exchange.sessionId()).isNull();
				assertThat(exchange.responseHeaders().firstValue("Mcp-Session-Id")).isPresent();
			});
			assertThat(exchanges).anySatisfy(exchange -> {
				assertThat(exchange.method()).isEqualTo("POST");
				assertThat(exchange.sessionId()).isNotBlank();
				assertThat(exchange.protocolVersion()).isEqualTo("2025-11-25");
				assertThat(exchange.responseHeaders().firstValue("Content-Type")).contains("text/event-stream");
			});
			// The initialized session cannot replace a bearer credential on the next request.
			credential.set(null);
			assertThatThrownBy(client::listTools).isInstanceOf(RuntimeException.class);
			assertThat(exchanges).anySatisfy(exchange -> {
				assertThat(exchange.authorized()).isFalse();
				assertThat(exchange.sessionId()).isNotBlank();
				assertThat(exchange.status()).isEqualTo(401);
				assertThat(exchange.responseHeaders().firstValue("WWW-Authenticate")).contains("Bearer realm=\"simple-org-chart-mcp\"");
			});
			credential.set(TOKEN);
			assertThat(client.listTools().tools()).hasSize(10);
			assertThat(client.closeGracefully()).isTrue();
		}
		assertThat(exchanges).anySatisfy(exchange -> {
			assertThat(exchange.method()).isEqualTo("DELETE");
			assertThat(exchange.authorized()).isTrue();
			assertThat(exchange.sessionId()).isNotBlank();
			assertThat(exchange.status()).isEqualTo(200);
			assertThat(exchange.responseHeaders().firstValue("Cache-Control")).contains("no-store");
		});
	}

	@Test
	void officialClientNegotiatesStreamableHttpAndReadsAllTenToolsIncludingBothCursorJourneys() {
		try (var client = client()) {
			var initialized = client.initialize();
			assertThat(initialized.protocolVersion()).isEqualTo("2025-11-25");
			assertThat(initialized.serverInfo().name()).isEqualTo("simple-org-chart");
			assertCapabilities(client);
			assertThat(client.listTools().tools()).extracting(tool -> tool.name()).containsExactlyInAnyOrderElementsOf(TOOLS);
			assertAllTools(client);

			List<String> people = collectPages(client, "search_people_by_name", Map.of("query", "Person"), "fullName");
			assertThat(people).containsExactly("Ada Person", "Bob Person", "Zed Person");
			List<String> roles = collectPages(client, "list_all_job_roles", Map.of(), "name");
			assertThat(roles).containsExactly("Analyst", "Engineer", "Unused Role");
		}
	}

	@Test
	void vacantManagerAndVacantTeamPositionsRemainPeopleShapedOverHttp() {
		jdbc.sql("DELETE FROM app_user WHERE id = :id").param("id", UUID.fromString(ROOT)).update();
		jdbc.sql("INSERT INTO org_position(id, manager_position_id, team_id, job_role_id) VALUES (:id, :manager, :team, :role)")
				.param("id", UUID.randomUUID()).param("manager", UUID.fromString("50000000-0000-0000-0000-000000000002"))
				.param("team", UUID.fromString(TEAM)).param("role", UUID.fromString(ENGINEER)).update();
		try (var client = initializedClient()) {
			JsonNode person = success(client, "get_person_by_id", Map.of("personId", ADA));
			assertThat(person.get("manager").isNull()).isTrue();
			assertThat(person.get("directReportCount").asLong()).isZero();
			assertThat(person.toString()).doesNotContain("position", "50000000");
			assertThat(success(client, "get_reporting_chain", Map.of("personId", ADA)).get("items")).hasSize(1);
			assertThat(success(client, "list_direct_reports", Map.of("personId", ADA)).get("items")).isEmpty();
			assertThat(success(client, "list_team_members", Map.of("teamId", TEAM)).get("items")).hasSize(2);
			assertThat(success(client, "get_team_size", Map.of("teamId", TEAM)).get("size").asLong()).isEqualTo(2);
		}
	}

	@Test
	void domainErrorsAndArgumentFailuresRemainStructuredAndDoNotEchoPrivateInput() {
		try (var client = initializedClient()) {
			error(client, "get_person_by_email", Map.of("email", "private-missing@example.test"), "PERSON_NOT_FOUND");
			error(client, "get_person_by_id", Map.of("personId", "00000000-0000-0000-0000-000000000099"), "PERSON_NOT_FOUND");
			error(client, "get_team_size", Map.of("teamName", "private-missing-team"), "TEAM_NOT_FOUND");
			error(client, "get_person_by_id", Map.of("personId", "private-invalid-id"), "INVALID_ARGUMENT");
			error(client, "search_people_by_name", Map.of("query", "ab"), "INVALID_ARGUMENT");
			error(client, "list_all_job_roles", Map.of("limit", 0), "INVALID_ARGUMENT");
			error(client, "list_all_job_roles", Map.of("limit", 1.5), "INVALID_ARGUMENT");
			error(client, "list_all_job_roles", Map.of("limit", "1"), "INVALID_ARGUMENT");
			error(client, "get_person_by_id", Map.of(), "INVALID_ARGUMENT");
			error(client, "get_person_by_id", java.util.Collections.singletonMap("personId", null), "INVALID_ARGUMENT");
			error(client, "get_person_by_id", Map.of("personId", List.of(ADA)), "INVALID_ARGUMENT");
			error(client, "list_direct_reports", Map.of("personId", ROOT, "email", "zed@example.test"), "INVALID_ARGUMENT");
			error(client, "get_team_size", Map.of("teamId", TEAM, "teamName", "Platform Private"), "INVALID_ARGUMENT");
			error(client, "search_people_by_name", Map.of("query", "Person", "cursor", "private-invalid-cursor"), "INVALID_CURSOR");
			String cursor = success(client, "search_people_by_name", Map.of("query", "Person", "limit", 1)).get("nextCursor").asString();
			error(client, "search_people_by_email", Map.of("query", "example.test", "limit", 1, "cursor", cursor), "INVALID_CURSOR");
			error(client, "search_people_by_name", Map.of("query", "Person", "limit", 2, "cursor", cursor), "INVALID_CURSOR");
		}
	}

	@Test
	void ambiguousTeamNamesReturnSafeActionableErrorsOverHttp() {
		teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Platform  Core", "#123456");
		teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Platform Core", "#abcdef");
		try (var client = initializedClient()) {
			for (String tool : List.of("list_team_members", "get_team_size")) {
				var result = client.callTool(new CallToolRequest(tool, Map.of("teamName", "Platform Core")));
				assertThat(result.isError()).isTrue();
				var error = payload(result);
				assertThat(error.get("code").asString()).isEqualTo("INVALID_ARGUMENT");
				assertThat(error.get("message").asString()).contains("teamId").doesNotContain("Platform", "Core");
				assertThat(error.get("correlationId").asString()).matches("[0-9a-f-]{36}");
			}
		}
	}

	@Test
	void supportedWriteInvalidatesPersonAndRoleCursors() {
		try (var client = initializedClient()) {
			String people = success(client, "search_people_by_name", Map.of("query", "Person", "limit", 1)).get("nextCursor").asString();
			String roles = success(client, "list_all_job_roles", Map.of("limit", 1)).get("nextCursor").asString();
			long before = revision();
			jobRoles.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"New Supported Role");
			assertThat(revision()).isEqualTo(before + 1);
			error(client, "search_people_by_name", Map.of("query", "Person", "limit", 1, "cursor", people), "STALE_CURSOR");
			error(client, "list_all_job_roles", Map.of("limit", 1, "cursor", roles), "STALE_CURSOR");
			assertThat(collectPages(client, "list_all_job_roles", Map.of(), "name"))
					.containsExactly("Analyst", "Engineer", "New Supported Role", "Unused Role");
		}
	}

	@Test
	void incompleteInstallationRejectsEveryToolWithoutDisclosingData() {
		jdbc.sql("UPDATE application_setup SET step = 'UNCLAIMED', owner_user_id=NULL, job_role_id=NULL, team_id=NULL WHERE id = 1").update();
		try (var client = initializedClient()) {
			for (String tool : TOOLS) error(client, tool, arguments(tool), "INSTALLATION_NOT_READY");
		}
	}

	@Test
	void rawHttpRejectsMissingMalformedUnknownDisabledAndRemovedCredentialsBeforeDispatch() throws Exception {
		try (var http = HttpClient.newHttpClient()) {
			for (String authorization : List.of("", "Basic not-bearer", "Bearer broken token", "Bearer unknown-token",
					"Bearer " + DISABLED_TOKEN, "Bearer " + REVOKED_TOKEN)) {
				for (String method : List.of("POST", "GET", "DELETE")) {
					var builder = HttpRequest.newBuilder(URI.create(baseUrl() + "/mcp"))
							.timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
							.header("Accept", "application/json, text/event-stream")
							.method(method, HttpRequest.BodyPublishers.ofString("not valid JSON; must never reach MCP"));
					if (!authorization.isEmpty()) builder.header("Authorization", authorization);
					var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
					assertThat(response.statusCode()).as("%s %s", method, authorization.split(" ")[0]).isEqualTo(401);
					assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer realm=\"simple-org-chart-mcp\"");
					assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
					assertThat(response.headers().firstValue("Mcp-Session-Id")).isEmpty();
					assertThat(response.headers().firstValue("Location")).isEmpty();
					assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
					assertThat(response.body()).isEmpty();
				}
			}
		}
	}

	@Test
	void malformedAuthenticatedEnvelopeNeverLeaksIntoTransportOrRootLogs() throws Exception {
		String marker = "private-malformed-envelope-" + UUID.randomUUID();
		String envelope = MAPPER.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 42,
				"params", Map.of("arguments", Map.of("query", marker))));
		Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
		ListAppender<ILoggingEvent> logs = new ListAppender<>();
		logs.start();
		root.addAppender(logs);
		try (var http = HttpClient.newHttpClient()) {
			var response = http.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/mcp"))
					.timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer " + TOKEN)
					.header("Content-Type", "application/json")
					.header("Accept", "application/json, text/event-stream")
					.POST(HttpRequest.BodyPublishers.ofString(envelope)).build(), HttpResponse.BodyHandlers.ofString());
			assertThat(response.statusCode()).isEqualTo(400);
			assertThat(response.body()).contains("Invalid message format");
			assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
			assertThat(response.body()).doesNotContain(marker, "query", "arguments", TOKEN, envelope);
			for (var event : logs.list) {
				assertThat(event.getFormattedMessage()).as(event.getLoggerName())
						.doesNotContain(marker, "query", "arguments", TOKEN, envelope);
				assertThat(event.getThrowableProxy()).as(event.getLoggerName()).isNull();
			}
			// Other diagnostics from this exact transport logger must remain observable.
			LoggerFactory.getLogger("org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider")
					.error("Safe transport diagnostic for privacy regression");
			assertThat(logs.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
					.isEqualTo("Safe transport diagnostic for privacy regression"));
		}
		finally { root.detachAppender(logs); logs.stop(); }
	}

	@Test
	void actualTransportAuditPreservesClientIdentityAndContainsOnlySafeMetadata() {
		Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
		ListAppender<ILoggingEvent> logs = new ListAppender<>();
		logs.start();
		root.addAppender(logs);
		try {
			String cursor;
			String failureCorrelationId;
			try (var client = initializedClient()) {
				assertAllTools(client);
				error(client, "search_people_by_name", Map.of("query", "private-search", "cursor", "private-cursor"), "INVALID_CURSOR");
				error(client, "search_people_by_name", Map.of("query", "Person", "private-extra-field", "private-extra-value"), "INVALID_ARGUMENT");
				// Inject only an otherwise unpredictable repository failure; transport, executor and serialization stay real.
				doThrow(new org.hibernate.exception.SQLGrammarException("private-exception database.internal " + TOKEN + " " + digest(TOKEN),
						new java.sql.SQLException("Ada Person ada@example.test 50000000-0000-0000-0000-000000000002"),
						"SELECT private-query FROM org_position"))
						.when(repository).findPersonById(UUID.fromString(ADA));
				var internal = client.callTool(new CallToolRequest("get_person_by_id", Map.of("personId", ADA)));
				assertThat(internal.isError()).isTrue();
				var failure = payload(internal);
				assertThat(failure.propertyNames()).containsExactlyInAnyOrder("code", "message", "correlationId");
				assertThat(failure.get("code").asString()).isEqualTo("INTERNAL_ERROR");
				assertThat(failure.get("message").asString()).isEqualTo("The tool could not be completed.");
				failureCorrelationId = failure.get("correlationId").asString();
				assertThat(failureCorrelationId).matches("[0-9a-f-]{36}");
				assertThat(failure.toString()).doesNotContain("private-exception", "SQL", "database.internal", "Ada Person", "ada@example.test", "50000000-0000-0000-0000-000000000002", TOKEN, "sha256:", "IllegalStateException", "SQLGrammarException", "private-query");
				cursor = success(client, "search_people_by_name", Map.of("query", "Person", "limit", 1)).get("nextCursor").asString();
				success(client, "search_people_by_name", Map.of("query", "Person", "limit", 1, "cursor", cursor));
				assertThat(client.closeGracefully()).isTrue();
			}
			var audit = logs.list.stream().filter(event -> event.getLoggerName().equals(McpAuditLogger.class.getName())).toList();
			assertThat(audit).hasSize(15);
			assertThat(audit.subList(0, 10)).extracting(event -> MAPPER.readTree(event.getFormattedMessage()).get("tool").asString())
					.containsExactlyElementsOf(TOOLS);
			for (int index = 0; index < audit.size(); index++) {
				var event = audit.get(index);
				var json = MAPPER.readTree(event.getFormattedMessage());
				assertThat(json.get("clientId").asString()).isEqualTo("http-e2e-client");
				assertThat(json.get("outcome").asString()).isEqualTo(index < 10 ? "SUCCESS" :
						List.of("INVALID_CURSOR", "INVALID_ARGUMENT", "INTERNAL_ERROR", "SUCCESS", "SUCCESS").get(index - 10));
				assertThat(json.propertyNames()).isSubsetOf("timestamp", "correlationId", "clientId", "tool", "outcome", "durationMs", "resultCount");
				assertThat(json.get("correlationId").asString()).matches("[0-9a-f-]{36}");
				assertThat(json.get("durationMs").asLong()).isNotNegative();
				assertThat(event.getThrowableProxy()).isNull();
			}
			assertThat(MAPPER.readTree(audit.get(12).getFormattedMessage()).get("correlationId").asString()).isEqualTo(failureCorrelationId);
			for (var event : logs.list) {
				assertThat(event.getThrowableProxy()).as(event.getLoggerName() + ": " + event.getFormattedMessage()).isNull();
				assertThat(event.getFormattedMessage()).doesNotContain(TOKEN, DISABLED_TOKEN, REVOKED_TOKEN, digest(TOKEN), cursor,
						"private-search", "private-cursor", "Ada Person", "Bob Person", "Zed Person", "ada@example.test",
						"Supplier Private", "fullName", "nextCursor", "directReportCount", "arguments=", "private-extra-field",
						"private-extra-value", "private-exception", "50000000-0000-0000-0000-000000000002", "SQL", "database.internal", "IllegalStateException", "SQLGrammarException", "private-query",
						"Platform Private", "Engineer", "Unused Role", ADA, BOB, ROOT, TEAM, ENGINEER, "\"items\"", "\"hasMore\"");
			}
		}
		finally { root.detachAppender(logs); logs.stop(); }
	}
}

/** Shared real-server fixture: all credentials are synthetic and only digests enter application properties. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.mcp.enabled=true", "app.mcp.allow-insecure-loopback=true",
		"app.mcp.cursor-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
})
abstract class McpHttpTestSupport extends PostgresIntegrationTest {
	static final JsonMapper MAPPER = JsonMapper.builder().build();
	static final String TOKEN = "http-e2e-test-token";
	static final String DISABLED_TOKEN = "http-e2e-disabled-token";
	// A previously provisioned credential removed from configuration when revoked.
	static final String REVOKED_TOKEN = "http-e2e-removed-token";
	static final String ADA = "10000000-0000-0000-0000-000000000001";
	static final String BOB = "10000000-0000-0000-0000-000000000002";
	static final String ROOT = "10000000-0000-0000-0000-000000000003";
	static final String TEAM = "20000000-0000-0000-0000-000000000001";
	static final String ENGINEER = "30000000-0000-0000-0000-000000000002";
	static final List<String> TOOLS = List.of("search_people_by_name", "search_people_by_email", "search_people_by_team",
			"get_person_by_email", "get_person_by_id", "list_direct_reports", "get_reporting_chain", "list_team_members",
			"get_team_size", "list_all_job_roles");
	@Autowired JdbcClient jdbc;
	@Autowired org.springframework.jdbc.core.JdbcTemplate historyJdbc;
	@LocalServerPort int port;

	@DynamicPropertySource
	static void credentials(DynamicPropertyRegistry properties) {
		properties.add("app.mcp.clients[0].id", () -> "http-e2e-client");
		properties.add("app.mcp.clients[0].token-digest", () -> digest(TOKEN));
		properties.add("app.mcp.clients[0].enabled", () -> true);
		properties.add("app.mcp.clients[1].id", () -> "disabled-client");
		properties.add("app.mcp.clients[1].token-digest", () -> digest(DISABLED_TOKEN));
		properties.add("app.mcp.clients[1].enabled", () -> false);
	}

	@BeforeEach
	void seedDirectory() {
		jdbc.sql("TRUNCATE app_user, team, job_role, user_identity, app_user_role, user_import_confirmation_receipt, organisation_import_confirmation_receipt CASCADE").update();
		com.jm.simpleorgchart.ConfiguredApplicationTestSupport.resetBaseline(historyJdbc);
		jdbc.sql("INSERT INTO team(id, name, colour) VALUES (:id, 'Platform Private', '#123456')").param("id", UUID.fromString(TEAM)).update();
		jdbc.sql("INSERT INTO job_role(id, name) VALUES ('30000000-0000-0000-0000-000000000001', 'Analyst'), ('30000000-0000-0000-0000-000000000002', 'Engineer'), ('30000000-0000-0000-0000-000000000003', 'Unused Role')").update();
		UUID rootPosition = UUID.fromString("50000000-0000-0000-0000-000000000001");
		UUID adaPosition = UUID.fromString("50000000-0000-0000-0000-000000000002");
		UUID bobPosition = UUID.fromString("50000000-0000-0000-0000-000000000003");
		jdbc.sql("INSERT INTO org_position(id, manager_position_id, team_id, job_role_id) VALUES (:root, NULL, NULL, :role), (:ada, :root, :team, :role), (:bob, :root, :team, :role)")
				.param("root", rootPosition).param("ada", adaPosition).param("bob", bobPosition)
				.param("team", UUID.fromString(TEAM)).param("role", UUID.fromString(ENGINEER)).update();
		jdbc.sql("INSERT INTO app_user(id, full_name, email, position_id, onboarding_state) VALUES (:id, 'Zed Person', 'zed@example.test', :position, 'PROVISIONED')")
				.param("id", UUID.fromString(ROOT)).param("position", rootPosition).update();
		jdbc.sql("INSERT INTO app_user(id, full_name, email, position_id, supplier_name, onboarding_state) VALUES (:id, 'Ada Person', 'ada@example.test', :position, 'Supplier Private', 'COMPLETE')")
				.param("id", UUID.fromString(ADA)).param("position", adaPosition).update();
		jdbc.sql("INSERT INTO app_user(id, full_name, email, position_id, onboarding_state) VALUES (:id, 'Bob Person', 'bob@example.test', :position, 'PROVISIONED')")
				.param("id", UUID.fromString(BOB)).param("position", bobPosition).update();
		jdbc.sql("INSERT INTO app_user_role(user_id, role) VALUES (:id, 'ADMIN')").param("id", UUID.fromString(ADA)).update();
		jdbc.sql("INSERT INTO user_identity(id, user_id, issuer, subject) VALUES ('40000000-0000-0000-0000-000000000001', :id, 'https://private-issuer.test', 'private-subject')")
				.param("id", UUID.fromString(ADA)).update();
	}

	String baseUrl() { return "http://127.0.0.1:" + port; }

	McpSyncClient client() {
		var transport = HttpClientStreamableHttpTransport.builder(baseUrl()).endpoint("/mcp")
				.httpRequestCustomizer((builder, method, uri, body, context) -> builder.setHeader("Authorization", "Bearer " + TOKEN))
				.build();
		return McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).initializationTimeout(Duration.ofSeconds(10)).build();
	}

	McpSyncClient initializedClient() {
		var client = client();
		try { client.initialize(); return client; }
		catch (RuntimeException exception) { client.close(); throw exception; }
	}

	void assertCapabilities(McpSyncClient client) {
		var capabilities = MAPPER.valueToTree(client.getServerCapabilities());
		assertThat(capabilities.get("tools")).isNotNull();
		for (String key : List.of("resources", "prompts", "completions", "sampling", "elicitation", "tasks")) {
			assertThat(capabilities.hasNonNull(key)).as(key).isFalse();
		}
		assertThat(client.getServerCapabilities().experimental()).isNullOrEmpty();
		assertThat(client.getServerCapabilities().extensions()).isNullOrEmpty();
	}

	void assertAllTools(McpSyncClient client) {
		assertThat(names(success(client, TOOLS.get(0), arguments(TOOLS.get(0))))).containsExactly("Ada Person", "Bob Person", "Zed Person");
		assertThat(names(success(client, TOOLS.get(1), arguments(TOOLS.get(1))))).containsExactly("Ada Person", "Bob Person", "Zed Person");
		assertThat(names(success(client, TOOLS.get(2), arguments(TOOLS.get(2))))).containsExactly("Ada Person", "Bob Person");
		JsonNode ada = success(client, TOOLS.get(3), arguments(TOOLS.get(3)));
		assertThat(ada.get("id").asString()).isEqualTo(ADA);
		assertThat(ada.get("supplierName").asString()).isEqualTo("Supplier Private");
		assertThat(ada.get("jobRole").get("name").asString()).isEqualTo("Engineer");
		assertThat(ada.get("team").get("name").asString()).isEqualTo("Platform Private");
		assertThat(ada.get("manager").get("id").asString()).isEqualTo(ROOT);
		JsonNode root = success(client, TOOLS.get(4), arguments(TOOLS.get(4)));
		assertThat(root.get("id").asString()).isEqualTo(ROOT);
		for (String field : List.of("supplierName", "team", "manager")) {
			assertThat(root.has(field)).as("explicit null: %s", field).isTrue();
			assertThat(root.get(field).isNull()).isTrue();
		}
		assertThat(root.get("directReportCount").asLong()).isEqualTo(2);
		assertThat(names(success(client, TOOLS.get(5), arguments(TOOLS.get(5))))).containsExactly("Ada Person", "Bob Person");
		assertThat(names(success(client, TOOLS.get(6), arguments(TOOLS.get(6))))).containsExactly("Ada Person", "Zed Person");
		assertThat(names(success(client, TOOLS.get(7), arguments(TOOLS.get(7))))).containsExactly("Ada Person", "Bob Person");
		assertThat(success(client, TOOLS.get(8), arguments(TOOLS.get(8))).get("size").asLong()).isEqualTo(2);
		assertThat(success(client, TOOLS.get(9), arguments(TOOLS.get(9))).get("items")).hasSize(3);
	}

	static Map<String, Object> arguments(String tool) {
		return switch (tool) {
			case "search_people_by_name" -> Map.of("query", "Person");
			case "search_people_by_email" -> Map.of("query", "example.test");
			case "search_people_by_team" -> Map.of("query", "Platform");
			case "get_person_by_email" -> Map.of("email", " ADA@EXAMPLE.TEST ");
			case "get_person_by_id", "list_direct_reports" -> Map.of("personId", ROOT);
			case "get_reporting_chain" -> Map.of("email", "ada@example.test");
			case "list_team_members" -> Map.of("teamId", TEAM);
			case "get_team_size" -> Map.of("teamName", "Platform Private");
			case "list_all_job_roles" -> Map.of();
			default -> throw new AssertionError(tool);
		};
	}

	JsonNode success(McpSyncClient client, String tool, Map<String, Object> arguments) {
		var result = client.callTool(new CallToolRequest(tool, arguments));
		assertThat(result.isError()).as("%s: %s", tool, result).isFalse();
		return payload(result);
	}

	JsonNode error(McpSyncClient client, String tool, Map<String, Object> arguments, String code) {
		var result = client.callTool(new CallToolRequest(tool, arguments));
		assertThat(result.isError()).isTrue();
		var json = payload(result);
		assertThat(json.propertyNames()).containsExactlyInAnyOrder("code", "message", "correlationId");
		assertThat(json.get("code").asString()).isEqualTo(code);
		assertThat(json.get("message").asString()).isEqualTo(McpErrorCode.valueOf(code).message());
		assertThat(json.get("correlationId").asString()).matches("[0-9a-f-]{36}");
		assertThat(json.toString()).doesNotContain("private-", "Exception", "SELECT", "app_user", TOKEN, "sha256:");
		return json;
	}

	JsonNode payload(CallToolResult result) {
		assertThat(result.structuredContent()).as("Structured payload: %s", result).isInstanceOf(Map.class);
		var json = MAPPER.valueToTree(result.structuredContent());
		assertThat(result.content()).hasSize(1);
		assertThat(result.content().getFirst()).isInstanceOf(TextContent.class);
		McpTextAssertions.assertEquivalent(MAPPER.readTree(((TextContent) result.content().getFirst()).text()), json);
		assertThat(json.toString()).doesNotContain("onboardingState", "rowVersion", "private-subject", "private-issuer", "ADMIN", "tokenDigest");
		return json;
	}

	List<String> collectPages(McpSyncClient client, String tool, Map<String, Object> arguments, String field) {
		List<String> values = new ArrayList<>();
		String cursor = null;
		for (int page = 0; page < 10; page++) {
			Map<String, Object> input = new java.util.HashMap<>(arguments);
			input.put("limit", 1);
			if (cursor != null) input.put("cursor", cursor);
			var result = success(client, tool, input);
			assertThat(result.get("items")).hasSize(1);
			values.add(result.get("items").get(0).get(field).asString());
			if (!result.get("hasMore").asBoolean()) {
				assertThat(result.has("nextCursor")).isFalse();
				return values;
			}
			assertThat(result.has("nextCursor")).isTrue();
			assertThat(result.get("nextCursor").asString()).isNotBlank().isNotEqualTo(cursor);
			cursor = result.get("nextCursor").asString();
		}
		throw new AssertionError("Pagination did not terminate");
	}

	List<String> names(JsonNode result) {
		List<String> values = new ArrayList<>();
		result.get("items").forEach(person -> values.add(person.get("fullName").asString()));
		return values;
	}

	long revision() { return jdbc.sql("SELECT organisation_revision FROM application_setup WHERE id = 1").query(Long.class).single(); }

	static String digest(String token) {
		try { return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
		catch (Exception exception) { throw new AssertionError(exception); }
	}
}

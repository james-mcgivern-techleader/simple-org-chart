package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.jm.simpleorgchart.orgimport.OrganisationDataSnapshotReader;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import tools.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.ai.mcp.server.common.autoconfigure.McpServerAutoConfiguration;
import org.springframework.ai.mcp.server.common.autoconfigure.McpServerJsonMapperAutoConfiguration;
import org.springframework.ai.mcp.server.webmvc.autoconfigure.McpServerStreamableHttpWebMvcAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

import tools.jackson.databind.json.JsonMapper;

class McpToolCatalogTests {
	static final JsonMapper MAPPER = new JsonMapper();
	static final String PERSON_ID = "00000000-0000-0000-0000-000000000001";
	static final String TEAM_ID = "00000000-0000-0000-0000-000000000002";
	static final String CORRELATION = "00000000-0000-0000-0000-000000000099";
	static final McpTeamView TEAM = new McpTeamView(UUID.fromString(TEAM_ID), "Platform", "#123456");
	static final McpJobRoleView ROLE = new McpJobRoleView(new UUID(0, 3), "Engineer");
	static final McpManagerView MANAGER = new McpManagerView(new UUID(0, 4), "Manager Example", "manager@example.com");
	static final McpPersonView PERSON = new McpPersonView(UUID.fromString(PERSON_ID), "Person Example",
			"person@example.com", "Supplier Example", TEAM, ROLE, MANAGER, 2);
	static final McpPersonView ROOT = new McpPersonView(MANAGER.id(), MANAGER.fullName(), MANAGER.email(),
			null, null, null, null, 1);
	static final List<String> NAMES = List.of("search_people_by_name", "search_people_by_email", "search_people_by_team",
			"get_person_by_email", "get_person_by_id", "list_direct_reports", "get_reporting_chain",
			"list_team_members", "get_team_size", "list_all_job_roles");

	@AfterEach
	void clearAuthentication() { SecurityContextHolder.clearContext(); }

	@Test
	void enabledCatalogueRegistersTheToolSpecifications() {
		new ApplicationContextRunner().withUserConfiguration(CatalogueDiscovery.class)
				.withPropertyValues("app.mcp.enabled=true")
				.withBean(JsonMapper.class, JsonMapper::new)
				.withBean(McpDirectoryService.class, () -> mock(McpDirectoryService.class))
				.run(context -> assertThat(context).hasBean("mcpTools"));
	}

	@Test
	void disabledCatalogueDoesNotCreateAnyToolBeansOrRequireDependencies() {
		new ApplicationContextRunner().withUserConfiguration(CatalogueDiscovery.class)
				.run(context -> {
					assertThat(context).hasNotFailed().doesNotHaveBean("mcpTools");
					assertThat(context).doesNotHaveBean(McpToolExecutor.class);
				});
	}

	@Test
	void springRegistersOnlyTheTenToolsWithNoOtherCapabilities() {
		new WebApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
				.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, McpServerJsonMapperAutoConfiguration.class,
						McpServerStreamableHttpWebMvcAutoConfiguration.class, McpServerAutoConfiguration.class))
				.withUserConfiguration(McpServerConfiguration.class, CatalogueDiscovery.class)
				.withBean(McpDirectoryService.class, () -> mock(McpDirectoryService.class))
				.withPropertyValues("app.mcp.enabled=true",
						"app.mcp.cursor-encryption-key=" + Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]),
						"app.mcp.clients[0].id=test-client", "app.mcp.clients[0].token-digest=sha256:" + "a".repeat(64),
						"app.mcp.clients[0].enabled=true")
				.run(context -> {
					assertThat(context).hasNotFailed().hasSingleBean(McpSyncServer.class);
					McpSyncServer server = context.getBean(McpSyncServer.class);
					assertThat(server.listTools()).extracting(tool -> tool.name()).containsExactlyInAnyOrderElementsOf(NAMES);
					assertThat(server.listResources()).isEmpty();
					assertThat(server.listResourceTemplates()).isEmpty();
					assertThat(server.listPrompts()).isEmpty();
					var capabilities = server.getServerCapabilities();
					assertThat(capabilities.tools()).isNotNull();
					assertThat(capabilities.resources()).isNull();
					assertThat(capabilities.prompts()).isNull();
					assertThat(capabilities.completions()).isNull();
					assertThat(capabilities.experimental()).isNullOrEmpty();
					assertThat(capabilities.extensions()).isNullOrEmpty();
				});
	}

	@Test
	void exactlyTenClosedReadOnlyToolsAreDeclared() {
		List<SyncToolSpecification> tools = fixture().tools;
		assertThat(tools).extracting(spec -> spec.tool().name()).containsExactlyElementsOf(NAMES);
		for (var specification : tools) {
			var tool = specification.tool();
			assertThat(tool.description()).isNotBlank();
			assertThat(tool.annotations().readOnlyHint()).isTrue();
			assertThat(tool.annotations().destructiveHint()).isFalse();
			assertThat(tool.annotations().idempotentHint()).isTrue();
			assertThat(tool.annotations().openWorldHint()).isFalse();
			for (var schema : List.of(tool.inputSchema(), tool.outputSchema())) {
				assertThat(schema).containsEntry("$schema", "https://json-schema.org/draft/2020-12/schema");
				assertThat(schema).containsEntry("type", "object").containsEntry("additionalProperties", false);
				assertClosedObjects(MAPPER.valueToTree(schema));
			}
			assertThat(tool.meta()).isNullOrEmpty();
		}
	}

	@Test
	void inputSchemasExposeOnlyTheApprovedFieldsAndConstraints() {
		Fixture f = fixture();
		for (String name : List.of("search_people_by_name", "search_people_by_email", "search_people_by_team")) {
			JsonNode input = input(f, name);
			assertFields(input, "query", "limit", "cursor");
			assertThat(input.get("required")).isEqualTo(MAPPER.valueToTree(List.of("query")));
			assertThat(input.at("/properties/query/minLength").intValue()).isEqualTo(3);
			assertThat(input.at("/properties/query/maxLength").intValue()).isEqualTo(200);
			assertValid(input, Map.of("query", "abc", "limit", 1));
			assertValid(input, Map.of("query", "a".repeat(200), "limit", 100, "cursor", "opaque"));
			for (String invalid : List.of("ab", "a".repeat(201), " abc", "\tabc", "   ", "\u2003abc")) {
				assertInvalid(input, Map.of("query", invalid));
			}
			assertInvalid(input, Map.of());
		}
		assertFields(input(f, "get_person_by_email"), "email");
		assertThat(input(f, "get_person_by_email").get("required")).isEqualTo(MAPPER.valueToTree(List.of("email")));
		assertFields(input(f, "get_person_by_id"), "personId");
		assertThat(input(f, "get_person_by_id").get("required")).isEqualTo(MAPPER.valueToTree(List.of("personId")));
		assertThat(input(f, "get_person_by_id").at("/properties/personId/format").asString()).isEqualTo("uuid");
		assertFields(input(f, "list_all_job_roles"), "limit", "cursor");
		assertThat(input(f, "list_all_job_roles").get("required")).isEqualTo(MAPPER.valueToTree(List.of()));
		for (String name : List.of("list_direct_reports", "get_reporting_chain", "list_team_members", "get_team_size")) {
			boolean team = name.contains("team");
			String id = team ? "teamId" : "personId";
			String alternative = team ? "teamName" : "email";
			JsonNode input = input(f, name);
			assertFields(input, name.startsWith("list_") ? new String[] { id, alternative, "limit", "cursor" }
					: new String[] { id, alternative });
			assertThat(input.get("oneOf").size()).isEqualTo(2);
			assertThat(input.at("/properties/" + id + "/format").asString()).isEqualTo("uuid");
			assertValid(input, Map.of(id, PERSON_ID));
			assertValid(input, Map.of(alternative, team ? "Platform" : "person@example.com"));
			assertInvalid(input, Map.of());
			assertInvalid(input, Map.of(id, PERSON_ID, alternative, "person@example.com"));
			assertInvalid(input, Map.of(id, "bad-uuid"));
		}
		for (var tool : f.tools) {
			JsonNode input = MAPPER.valueToTree(tool.tool().inputSchema());
			Map<String, Object> valid = arguments(tool.tool().name());
			assertValid(input, valid);
			var extra = new java.util.HashMap<>(valid);
			extra.put("unexpected", "value");
			assertInvalid(input, extra);
			if (input.at("/properties/limit").isMissingNode()) continue;
			assertThat(input.at("/properties/limit/default").intValue()).isEqualTo(25);
			assertThat(input.at("/properties/limit/type").asString()).isEqualTo("integer");
			for (Object invalid : List.of(0, 101, 1.5, "25")) {
				var badLimit = new java.util.HashMap<>(valid);
				badLimit.put("limit", invalid);
				assertInvalid(input, badLimit);
			}
		}
	}

	@Test
	void maximumApplicationEmailRemainsSchemaValidInPersonAndManagerOutput() {
		String email = maximumApplicationEmail();
		var person = new McpPersonView(PERSON.id(), PERSON.fullName(), email, null, null, null,
				new McpManagerView(MANAGER.id(), MANAGER.fullName(), email), 0);
		Fixture f = fixture();
		when(f.repository.findPersonByEmail(email)).thenReturn(Optional.of(person));
		var result = f.call("get_person_by_email", Map.of("email", email));
		assertThat(result.isError()).isFalse();
		var facts = MAPPER.valueToTree(result.structuredContent());
		assertThat(facts.get("email").asString()).isEqualTo(email);
		assertValid(MAPPER.valueToTree(f.tool("get_person_by_email").tool().outputSchema()), facts);
		assertValid(MAPPER.valueToTree(f.tool("get_person_by_id").tool().outputSchema()), facts);
		for (String tool : List.of("search_people_by_name", "search_people_by_email", "search_people_by_team",
				"list_direct_reports", "list_team_members")) {
			assertValid(MAPPER.valueToTree(f.tool(tool).tool().outputSchema()), new McpPage<>(List.of(person), false, null));
		}
		assertValid(MAPPER.valueToTree(f.tool("get_reporting_chain").tool().outputSchema()), Map.of("items", List.of(person)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "get_person_by_email", "list_direct_reports", "get_reporting_chain" })
	void exactEmailInputSchemaAcceptsMaximumApplicationEmail(String tool) {
		JsonNode schema = input(fixture(), tool);
		String email = maximumApplicationEmail();
		assertValid(schema, Map.of("email", email));
		assertInvalid(schema, Map.of("email", "a" + email));
	}

	private static String maximumApplicationEmail() {
		String email = "a".repeat(64) + "@" + String.join(".", java.util.Collections.nCopies(4, "b".repeat(63)));
		assertThat(email).hasSize(320);
		return EmailAddress.of(email).value();
	}

	@Test
	void everyHandlerReturnsSchemaValidFactsAndEquivalentNonemptyText() {
		Fixture f = fixture();
		for (var tool : f.tools) {
			String name = tool.tool().name();
			CallToolResult result = f.call(name, arguments(name));
			assertThat(result.isError()).as(name).isFalse();
			JsonNode facts = MAPPER.valueToTree(result.structuredContent());
			assertValid(MAPPER.valueToTree(tool.tool().outputSchema()), facts);
			assertThat(result.content()).hasSize(1);
			String text = ((TextContent) result.content().getFirst()).text();
			assertThat(text).isNotBlank();
			McpTextAssertions.assertEquivalent(MAPPER.readTree(text), facts);
			if (name.equals("get_team_size")) {
				assertThat(facts.get("size").longValue()).isEqualTo(7);
				assertThat(facts.get("team")).isEqualTo(MAPPER.valueToTree(TEAM));
			}
			else if (name.equals("get_reporting_chain")) {
				assertThat(facts.get("items")).isEqualTo(MAPPER.valueToTree(List.of(PERSON, ROOT)));
			}
			else if (name.startsWith("get_person")) assertThat(facts).isEqualTo(MAPPER.valueToTree(PERSON));
			else {
				assertThat(facts.get("items")).isEqualTo(MAPPER.valueToTree(name.equals("list_all_job_roles") ? List.of(ROLE) : List.of(PERSON)));
				assertThat(facts.get("hasMore").booleanValue()).isFalse();
				assertThat(facts.has("nextCursor")).isFalse();
			}
		}
	}

	@Test
	void alternativeReferencesAndContinuationArgumentsReachTheTypedFacade() {
		Fixture f = fixture();
		for (String name : List.of("list_direct_reports", "get_reporting_chain")) {
			assertThat(f.call(name, Map.of("email", " PERSON@EXAMPLE.COM ")).isError()).isFalse();
		}
		for (String name : List.of("list_team_members", "get_team_size")) {
			assertThat(f.call(name, Map.of("teamName", " Platform ")).isError()).isFalse();
		}
		var firstKey = new McpCursor.OrderingKey("person example", "person@example.com", PERSON.id());
		var secondKey = new McpCursor.OrderingKey("manager example", "manager@example.com", ROOT.id());
		when(f.repository.searchPeopleByName("Person", null, 2)).thenReturn(new McpRepositorySlice<>(List.of(PERSON, ROOT), List.of(firstKey, secondKey)));
		when(f.repository.searchPeopleByName("Person", firstKey, 2)).thenReturn(new McpRepositorySlice<>(List.of(ROOT), List.of(secondKey)));
		var first = MAPPER.valueToTree(f.call("search_people_by_name", Map.of("query", "Person", "limit", 1)).structuredContent());
		assertThat(first.get("hasMore").booleanValue()).isTrue();
		assertThat(first.get("items").size()).isEqualTo(1);
		String next = first.get("nextCursor").asString();
		var second = MAPPER.valueToTree(f.call("search_people_by_name", Map.of("query", "Person", "limit", 1, "cursor", next)).structuredContent());
		assertThat(second.get("items")).isEqualTo(MAPPER.valueToTree(List.of(ROOT)));
		assertThat(second.get("hasMore").booleanValue()).isFalse();
		assertThat(second.has("nextCursor")).isFalse();
		assertError(f.call("search_people_by_name", Map.of("query", "Person", "limit", 2, "cursor", next)), "INVALID_CURSOR");
	}

	@Test
	void outputSchemasRejectMissingFactsExtraFieldsAndInvalidCounts() {
		Fixture f = fixture();
		JsonNode schema = MAPPER.valueToTree(f.tool("get_person_by_id").tool().outputSchema());
		var person = MAPPER.valueToTree(PERSON).deepCopy();
		assertThat(schema.get("required").size()).isEqualTo(8);
		assertFields(schema, "id", "fullName", "email", "supplierName", "team", "jobRole", "manager", "directReportCount");
		assertValid(schema, ROOT);
		for (String field : List.of("id", "fullName", "email", "supplierName", "team", "jobRole", "manager", "directReportCount")) {
			var missing = (tools.jackson.databind.node.ObjectNode) person.deepCopy();
			missing.remove(field);
			assertInvalid(schema, missing);
		}
		var negative = (tools.jackson.databind.node.ObjectNode) person.deepCopy();
		negative.put("directReportCount", -1);
		assertInvalid(schema, negative);
		var extra = (tools.jackson.databind.node.ObjectNode) person.deepCopy();
		extra.withObject("manager").put("extra", "value");
		assertInvalid(schema, extra);
		JsonNode pageSchema = MAPPER.valueToTree(f.tool("list_all_job_roles").tool().outputSchema());
		assertFields(pageSchema, "items", "hasMore", "nextCursor");
		assertValid(pageSchema, new McpPage<>(List.of(ROLE), true, "opaque"));
		assertValid(pageSchema, new McpPage<>(List.of(), false, null));
	}

	@Test
	void handlersRejectUnknownNullAndWronglyTypedArgumentsThroughTheSafeExecutor() {
		Fixture f = fixture();
		for (String name : NAMES) {
			var unknown = new java.util.HashMap<>(arguments(name));
			unknown.put("extra", "sensitive-argument");
			assertError(f.call(name, unknown), "INVALID_ARGUMENT");
			for (String field : f.tool(name).tool().inputSchema().get("properties") instanceof Map<?, ?> fields
					? fields.keySet().stream().map(Object::toString).toList() : List.<String>of()) {
				var wrong = new java.util.HashMap<>(arguments(name));
				wrong.put(field, null);
				assertError(f.call(name, wrong), "INVALID_ARGUMENT");
				wrong.put(field, List.of("not-a-scalar"));
				assertError(f.call(name, wrong), "INVALID_ARGUMENT");
			}
		}
		assertError(f.call("get_person_by_id", Map.of()), "INVALID_ARGUMENT");
		assertError(f.call("get_person_by_id", Map.of("personId", "1-1-1-1-1")), "INVALID_ARGUMENT");
		assertError(f.call("get_person_by_email", Map.of("email", "bad")), "INVALID_ARGUMENT");
		assertError(f.call("list_direct_reports", Map.of("personId", PERSON_ID, "email", "person@example.com")), "INVALID_ARGUMENT");
		for (Object limit : List.of(0, 101, 1.5, "1", Long.MAX_VALUE)) {
			assertError(f.call("list_all_job_roles", Map.of("limit", limit)), "INVALID_ARGUMENT");
		}
		assertThat(f.call("list_all_job_roles", Map.of("limit", 25L)).isError()).isFalse();
		assertThat(f.call("list_all_job_roles", null).isError()).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = { "search_people_by_name", "search_people_by_email", "search_people_by_team", "get_person_by_email",
			"get_person_by_id", "list_direct_reports", "get_reporting_chain", "list_team_members", "get_team_size", "list_all_job_roles" })
	void everyHandlerMapsDomainFailuresInsteadOfThrowing(String name) {
		Fixture f = fixture();
		when(f.setup.isComplete()).thenReturn(false);
		assertError(f.call(name, arguments(name)), "INSTALLATION_NOT_READY");
	}

	static void assertError(CallToolResult result, String code) {
		assertThat(result.isError()).isTrue();
		JsonNode error = MAPPER.valueToTree(result.structuredContent());
		assertThat(error.propertyNames()).containsExactlyInAnyOrder("code", "message", "correlationId");
		assertThat(error.get("code").asString()).isEqualTo(code);
		assertThat(error.get("message").asString()).isNotBlank();
		assertThat(error.get("correlationId").asString()).isEqualTo(CORRELATION);
	}

	static Map<String, Object> arguments(String name) {
		return switch (name) {
			case "search_people_by_name", "search_people_by_email", "search_people_by_team" -> Map.of("query", "Person");
			case "get_person_by_email" -> Map.of("email", "person@example.com");
			case "get_person_by_id", "list_direct_reports", "get_reporting_chain" -> Map.of("personId", PERSON_ID);
			case "list_team_members", "get_team_size" -> Map.of("teamId", TEAM_ID);
			case "list_all_job_roles" -> Map.of();
			default -> throw new AssertionError(name);
		};
	}

	static Fixture fixture() { authenticate(); return new Fixture(); }
	static void authenticate() {
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
				new McpClientPrincipal("test-client"), "raw-bearer-token", List.of()));
	}

	static class Fixture {
		final ApplicationSetupService setup = mock(ApplicationSetupService.class);
		final McpDirectoryRepository repository = mock(McpDirectoryRepository.class);
		final List<SyncToolSpecification> tools;
		Fixture() {
			when(setup.isComplete()).thenReturn(true);
			var revisions = mock(OrganisationDataSnapshotReader.class);
			when(revisions.currentRevision()).thenReturn(1L);
			var cursor = new McpCursorCodec(Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]),
					Duration.ofMinutes(15), Clock.systemUTC(), new SecureRandom());
			var service = new McpDirectoryService(setup, revisions, repository, cursor);
			var results = new McpToolResultFactory(MAPPER);
			var executor = new McpToolExecutor(results, new McpAuditLogger(MAPPER),
					Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneOffset.UTC), () -> CORRELATION);
			tools = new McpToolCatalog().mcpTools(service, executor, results);
			var people = new McpRepositorySlice<>(List.of(PERSON),
					List.of(new McpCursor.OrderingKey("person example", "person@example.com", PERSON.id())));
			when(repository.searchPeopleByName("Person", null, 26)).thenReturn(people);
			when(repository.searchPeopleByEmail("Person", null, 26)).thenReturn(people);
			when(repository.searchPeopleByTeam("Person", null, 26)).thenReturn(people);
			when(repository.findPersonById(PERSON.id())).thenReturn(Optional.of(PERSON));
			when(repository.findPersonByEmail(PERSON.email())).thenReturn(Optional.of(PERSON));
			when(repository.findTeamById(TEAM.id())).thenReturn(Optional.of(TEAM));
			when(repository.findTeamsByName(TEAM.name())).thenReturn(List.of(TEAM));
			when(repository.listDirectReports(PERSON.id(), null, 26)).thenReturn(people);
			when(repository.listTeamMembers(TEAM.id(), null, 26)).thenReturn(people);
			when(repository.countTeamMembers(TEAM.id())).thenReturn(7L);
			when(repository.reportingChain(PERSON.id(), 1_000)).thenReturn(new McpReportingChainRead(List.of(PERSON, ROOT), false, false, false));
			when(repository.listJobRoles(null, 26)).thenReturn(new McpRepositorySlice<>(List.of(ROLE),
					List.of(new McpCursor.OrderingKey("engineer", "Engineer", ROLE.id()))));
		}
		SyncToolSpecification tool(String name) {
			return tools.stream().filter(spec -> name.equals(spec.tool().name())).findFirst().orElseThrow();
		}
		CallToolResult call(String name, Map<String, Object> arguments) {
			return tool(name).callHandler().apply(null, new CallToolRequest(name, arguments));
		}
	}

	private static JsonNode input(Fixture f, String name) { return MAPPER.valueToTree(f.tool(name).tool().inputSchema()); }
	private static void assertFields(JsonNode schema, String... fields) {
		assertThat(schema.get("properties").propertyNames()).containsExactlyInAnyOrder(fields);
	}
	static void assertClosedObjects(JsonNode node) {
		if (node.isObject() && node.path("type").asString("").equals("object")) {
			assertThat(node.path("additionalProperties").isBoolean()).isTrue();
			assertThat(node.path("additionalProperties").booleanValue()).isFalse();
		}
		for (JsonNode child : node) assertClosedObjects(child);
	}
	static void assertValid(JsonNode schema, Object value) {
		assertThat(SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(schema)
				.validate(MAPPER.valueToTree(value), context -> context.executionConfig(config -> config.formatAssertionsEnabled(true))))
				.as("schema accepts %s", value).isEmpty();
	}
	static void assertInvalid(JsonNode schema, Object value) {
		assertThat(SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(schema)
				.validate(MAPPER.valueToTree(value), context -> context.executionConfig(config -> config.formatAssertionsEnabled(true))))
				.as("schema rejects %s", value).isNotEmpty();
	}

	@Configuration(proxyBeanMethods = false)
	@ComponentScan(basePackageClasses = McpDirectoryService.class, useDefaultFilters = false,
			includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
					pattern = "com\\.jm\\.simpleorgchart\\.mcp\\.McpToolCatalog"))
	static class CatalogueDiscovery { }
}

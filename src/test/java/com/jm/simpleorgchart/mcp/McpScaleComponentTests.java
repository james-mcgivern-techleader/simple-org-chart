package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.mcp.server.common.autoconfigure.McpServerJsonMapperAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.type.TypeReference;

@DataJpaTest(showSql = false, properties = {
		"spring.jpa.properties.hibernate.generate_statistics=true",
		"logging.level.org.hibernate.stat=OFF",
		"logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF",
		"spring.jpa.properties.hibernate.session_factory.statement_inspector=com.jm.simpleorgchart.mcp.McpScaleComponentTests$SqlCapture"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({ FlywayAutoConfiguration.class, JacksonAutoConfiguration.class,
		McpServerJsonMapperAutoConfiguration.class })
@Import(McpDirectoryRepositoryImpl.class)
class McpScaleComponentTests extends PostgresIntegrationTest {

	private static final Path DIAGNOSTICS = Path.of("target", "mcp-scale");
	@Autowired private McpDirectoryRepository repository;
	@Autowired private JdbcClient jdbc;
	@Autowired private EntityManager entityManager;
	@Autowired private JsonMapper mapper;

	@BeforeEach
	void seedCatalogue() throws Exception {
		Files.createDirectories(DIAGNOSTICS);
		jdbc.sql("""
				INSERT INTO team(id, name, colour)
				SELECT ('00000000-0000-0001-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       'Team ' || lpad(n::text, 4, '0'), '#123456'
				FROM generate_series(1, 100) AS n
				""").update();
		jdbc.sql("""
				INSERT INTO job_role(id, name)
				SELECT ('00000000-0000-0002-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       'Role ' || lpad(n::text, 4, '0')
				FROM generate_series(1, 337) AS n
				""").update();
		jdbc.sql("""
				INSERT INTO org_position(id, manager_position_id, team_id, job_role_id)
				SELECT ('00000000-0000-0003-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       CASE WHEN n IN (1, 1001) THEN NULL ELSE
				           ('00000000-0000-0003-0000-' || lpad(to_hex(CASE WHEN n <= 1000 THEN n - 1 WHEN n > 9700 THEN 1000 ELSE 1001 END), 12, '0'))::uuid END,
				       ('00000000-0000-0001-0000-' || lpad(to_hex((n - 1) / 100 + 1), 12, '0'))::uuid,
				       ('00000000-0000-0002-0000-' || lpad(to_hex((n - 1) % 300 + 1), 12, '0'))::uuid
				FROM generate_series(1, 10000) AS n
				""").update();
		jdbc.sql("""
				INSERT INTO app_user(id, full_name, email, position_id, onboarding_state)
				SELECT ('00000000-0000-0000-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       CASE WHEN n % 2 = 0 THEN 'Person ' ELSE 'pERSON ' END || lpad((n / 2)::text, 5, '0'),
				       'person' || lpad(n::text, 5, '0') || '@example.test',
				       ('00000000-0000-0003-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       'COMPLETE'
				FROM generate_series(1, 10000) AS n
				""").update();
		// Interleaved vacancies must never affect people ordering, counts, or page boundaries.
		jdbc.sql("""
				INSERT INTO org_position(id, manager_position_id, team_id, job_role_id)
				SELECT ('00000000-0000-0004-0000-' || lpad(to_hex(n), 12, '0'))::uuid,
				       :manager, :team, :role FROM generate_series(1, 1000) AS n
				""").param("manager", id(3, 1000)).param("team", id(1, 50)).param("role", id(2, 1)).update();
		for (String table : List.of("app_user", "org_position", "team", "job_role")) jdbc.sql("ANALYZE " + table).update();
	}

	@AfterEach
	void noEntityHydration() {
		assertThat(statistics().getEntityLoadCount()).isZero();
		SqlCapture.statements.remove();
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members", "roles" })
	void walksFirstMiddleAndFinalKeysetPagesWithoutSkipsDuplicatesOrUnboundedReads(String collection) {
		assertThat(jdbc.sql("SELECT COUNT(*) FROM app_user").query(Long.class).single()).isEqualTo(10_000);
		int first = collection.equals("reports") ? 9_701 : collection.equals("members") ? 4_901 : 1;
		int last = collection.equals("members") ? 5_000 : collection.equals("roles") ? 337 : 10_000;
		int limit = collection.equals("members") ? 25 : 100;
		List<UUID> actual = new ArrayList<>();
		McpCursor.OrderingKey after = null;
		int pageCount = (last - first + limit) / limit;
		for (int page = 0; page < pageCount; page++) {
			McpCursor.OrderingKey boundary = after;
			McpRepositorySlice<?> slice = oneQuery(() -> collection(collection, boundary, limit + 1));
			int remaining = last - first + 1 - page * limit;
			assertThat(slice.rows()).hasSize(Math.min(limit + 1, remaining)).hasSizeLessThanOrEqualTo(101);
			assertThat(statistics().getQueryStatistics(SqlCapture.statements.get().getFirst()).getExecutionRowCount())
					.isEqualTo(slice.rows().size());
			int visible = Math.min(limit, slice.rows().size());
			List<UUID> ids = slice.rows().subList(0, visible).stream().map(row -> row instanceof McpPersonView person
					? person.id() : ((McpJobRoleView) row).id()).toList();
			assertThat(ids).containsExactlyElementsOf(ids(collection.equals("roles") ? 2 : 0,
					first + page * limit, first + page * limit + visible - 1));
			actual.addAll(ids);
			after = slice.orderingKeys().get(visible - 1);
			if (page == 0 || page == pageCount / 2 || page == pageCount - 1) {
				System.out.printf("MCP SCALE %s page=%d repositoryRows=%d first=%s last=%s%n",
						collection, page + 1, slice.rows().size(), ids.getFirst(), ids.getLast());
			}
		}
		assertThat(actual).containsExactlyElementsOf(ids(collection.equals("roles") ? 2 : 0, first, last))
				.doesNotHaveDuplicates();
		McpCursor.OrderingKey finalBoundary = after;
		assertThat(oneQuery(() -> collection(collection, finalBoundary, limit + 1)).rows()).isEmpty();
	}

	@Test
	void readsExactlyOneThousandChainPeopleInOneDataQuery() {
		McpReportingChainRead chain = oneQuery(() -> repository.reportingChain(id(0, 1_000), 1_000));
		assertThat(chain.people()).extracting(McpPersonView::id)
				.containsExactlyElementsOf(IntStream.iterate(1_000, n -> n > 0, n -> n - 1).mapToObj(n -> id(0, n)).toList());
		assertThat(chain.cycleDetected()).isFalse();
		assertThat(chain.danglingManager()).isFalse();
		assertThat(chain.limitExceeded()).isFalse();
		assertThat(statistics().getQueryStatistics(SqlCapture.statements.get().getFirst()).getExecutionRowCount()).isEqualTo(1_000);
	}

	@Test
	void deepChainStopsAtVacancyWithoutSkippingToAnOccupiedAncestor() {
		jdbc.sql("DELETE FROM app_user WHERE id = :id").param("id", id(0, 500)).update();
		McpReportingChainRead chain = oneQuery(() -> repository.reportingChain(id(0, 1_000), 1_000));
		assertThat(chain.people()).extracting(McpPersonView::id)
				.containsExactlyElementsOf(IntStream.iterate(1_000, n -> n > 500, n -> n - 1).mapToObj(n -> id(0, n)).toList());
		assertThat(chain.people().getLast().manager()).isNull();
		assertThat(chain.cycleDetected()).isFalse();
		assertThat(chain.danglingManager()).isFalse();
		assertThat(chain.limitExceeded()).isFalse();
	}

	@Test
	void recordsActualQueryPlansAndUsesIndexesForSelectiveAndOrderedPaths() throws Exception {
		assertPlan("exact-id", () -> repository.findPersonById(id(0, 5_000)), "app_user_pkey", id(0, 5_000), 1);
		assertPlan("exact-email", () -> repository.findPersonByEmail("person05000@example.test"),
				"ux_app_user_email_lower", "person05000@example.test", 1);
		assertPlan("person-order", () -> repository.searchPeopleByName("person", null, 101),
				"ix_app_user_mcp_person_order", "person", 101);
		assertPlan("manager-order", () -> repository.listDirectReports(id(0, 1_000), null, 101),
				"ix_org_position_manager_order", id(0, 1_000), 101);
		// A manager with most of the catalogue can legitimately use the general person-order index.
		assertPlan("manager-broad", () -> repository.listDirectReports(id(0, 1_001), null, 101), null, id(0, 1_001), 101);
		assertPlan("team-order", () -> repository.listTeamMembers(id(1, 50), null, 26),
				"ix_org_position_team_order", id(1, 50), 26);
		assertPlan("chain", () -> repository.reportingChain(id(0, 1_000), 1_000), null, id(0, 1_000), 1_001, 1_000, 1_001);
		assertPlan("team-substring", () -> repository.searchPeopleByTeam("0100", null, 101), null, "0100", 101);
		assertPlan("name-substring-miss", () -> repository.searchPeopleByName("absent", null, 101), null, "absent", 101);
		assertPlan("email-substring-miss", () -> repository.searchPeopleByEmail("absent", null, 101), null, "absent", 101);
	}

	@ParameterizedTest
	@ValueSource(strings = { "ascii", "four-byte-unicode", "three-byte-bmp", "escaped-ascii" })
	void maximumApplicationFieldsFitWireBudgetsWithoutTruncation(String alphabet) throws Exception {
		String unit = switch (alphabet) {
			case "ascii" -> "x";
			case "four-byte-unicode" -> "\uD83D\uDE00";
			case "three-byte-bmp" -> "\u4e2d";
			case "escaped-ascii" -> "\\";
			default -> throw new IllegalArgumentException(alphabet);
		};
		String name = unit.repeat(200 / unit.length());
		// EmailAddress accepts ASCII only; retain its maximum supported length in every alphabet case.
		String email = com.jm.simpleorgchart.user.EmailAddress.of("x".repeat(307) + "@example.test").value();
		List<McpPersonView> people = IntStream.rangeClosed(1, 1_000).mapToObj(n -> new McpPersonView(
				id(0, n), name, email, name, new McpTeamView(id(1, n), name, "#ffffff"),
				new McpJobRoleView(id(2, n), name), new McpManagerView(id(0, n + 1), name, email), 10_000)).toList();
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		McpCursorCodec cursors = new McpCursorCodec(Base64.getUrlEncoder().withoutPadding().encodeToString(key),
				Duration.ofMinutes(15), Clock.systemUTC(), new SecureRandom());
		String cursor = cursors.encode(new McpCursor("search_people_by_name", "f".repeat(64), 100, Long.MAX_VALUE,
				new McpCursor.OrderingKey(name, email, people.get(99).id())));
		McpToolResultFactory results = new McpToolResultFactory(mapper);
		assertWire(alphabet + "-page", results.success(new McpPage<>(people.subList(0, 100), true, cursor)),
				people.subList(0, 100), 768 * 1_024);
		assertWire(alphabet + "-chain", results.chain(people), people, 8 * 1_024 * 1_024);
	}

	private void assertWire(String label, CallToolResult result, List<McpPersonView> expected, int budget) throws Exception {
		// Spring AI's servlet transport wraps this same Spring JsonMapper in JacksonMcpJsonMapper.
		byte[] bytes = new JacksonMcpJsonMapper(mapper).writeValueAsBytes(JSONRPCResponse.result("scale", result));
		JsonNode wire = mapper.readTree(bytes).get("result");
		JsonNode structured = wire.get("structuredContent");
		assertThat(mapper.convertValue(structured.get("items"), new TypeReference<List<McpPersonView>>() { }))
				.containsExactlyElementsOf(expected);
		McpTextAssertions.assertEquivalent(mapper.readTree(wire.get("content").get(0).get("text").asString()), structured);
		String evidence = "%s bytes=%d budget=%d people=%d%n".formatted(label, bytes.length, budget, expected.size());
		System.out.print("MCP PAYLOAD " + evidence);
		Files.writeString(DIAGNOSTICS.resolve(label + ".txt"), evidence, StandardCharsets.UTF_8);
		assertThat(bytes.length).as(label).isLessThanOrEqualTo(budget);
	}

	private void assertPlan(String label, Supplier<?> read, String expectedIndex, Object... parameters) throws Exception {
		oneQuery(read);
		String sql = SqlCapture.statements.get().getFirst();
		String json = jdbc.sql("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + sql).params(parameters).query(String.class).single();
		Files.writeString(DIAGNOSTICS.resolve(label + ".json"), json, StandardCharsets.UTF_8);
		JsonNode plan = mapper.readTree(json).get(0);
		System.out.printf("MCP PLAN %s executionMs=%s sharedHitBlocks=%s diagnostics=%s%n", label,
				plan.get("Execution Time"), plan.get("Plan").get("Shared Hit Blocks"), DIAGNOSTICS.resolve(label + ".json"));
		if (expectedIndex != null) {
			assertThat(nodes(plan.get("Plan"))).anySatisfy(node -> {
				assertThat(node.path("Index Name").asString()).isEqualTo(expectedIndex);
			});
		}
	}

	private static List<JsonNode> nodes(JsonNode node) {
		List<JsonNode> result = new ArrayList<>();
		result.add(node);
		for (JsonNode child : node.path("Plans")) result.addAll(nodes(child));
		return result;
	}

	private McpRepositorySlice<?> collection(String collection, McpCursor.OrderingKey after, int fetchSize) {
		return switch (collection) {
			case "name" -> repository.searchPeopleByName("person", after, fetchSize);
			case "email" -> repository.searchPeopleByEmail("example", after, fetchSize);
			case "team" -> repository.searchPeopleByTeam("team", after, fetchSize);
			case "reports" -> repository.listDirectReports(id(0, 1_000), after, fetchSize);
			case "members" -> repository.listTeamMembers(id(1, 50), after, fetchSize);
			case "roles" -> repository.listJobRoles(after, fetchSize);
			default -> throw new IllegalArgumentException(collection);
		};
	}

	private <T> T oneQuery(Supplier<T> read) {
		statistics().clear();
		SqlCapture.statements.get().clear();
		T result = read.get();
		assertThat(SqlCapture.statements.get()).hasSize(1);
		assertThat(statistics().getPrepareStatementCount()).isEqualTo(1);
		assertThat(statistics().getEntityLoadCount()).isZero();
		return result;
	}

	private org.hibernate.stat.Statistics statistics() {
		return entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
	}

	private static UUID id(int kind, int number) { return new UUID(kind, number); }
	private static List<UUID> ids(int kind, int first, int last) {
		return IntStream.rangeClosed(first, last).mapToObj(n -> id(kind, n)).toList();
	}

	public static final class SqlCapture implements StatementInspector {
		static final ThreadLocal<List<String>> statements = ThreadLocal.withInitial(ArrayList::new);
		@Override public String inspect(String sql) { statements.get().add(sql); return sql; }
	}
}

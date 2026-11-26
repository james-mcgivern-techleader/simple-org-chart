package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;

import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.jm.simpleorgchart.PostgresIntegrationTest;

import tools.jackson.databind.json.JsonMapper;

@DataJpaTest(properties = {
		"spring.jpa.properties.hibernate.generate_statistics=true",
		"spring.jpa.properties.hibernate.session_factory.statement_inspector=com.jm.simpleorgchart.mcp.McpDirectoryRepositoryTests$SqlCapture"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(McpDirectoryRepositoryImpl.class)
class McpDirectoryRepositoryTests extends PostgresIntegrationTest {

	@Autowired private McpDirectoryRepository repository;
	@Autowired private JdbcClient jdbc;
	@Autowired private EntityManager entityManager;

	@BeforeEach
	void resetQueryEvidence() {
		SqlCapture.statements.get().clear();
		entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics().clear();
	}

	@AfterEach
	void neverReadsApplicationRolesOrHydratesEntities() {
		assertThat(SqlCapture.statements.get()).allSatisfy(sql ->
				assertThat(sql.toLowerCase(Locale.ROOT)).doesNotContain("app_user_role", "user_identity"));
		assertThat(entityManager.getEntityManagerFactory().unwrap(SessionFactory.class)
				.getStatistics().getEntityLoadCount()).isZero();
		SqlCapture.statements.remove();
	}

	@Test
	void projectsEveryPersonFieldWithOneManagerReferenceAndImmediateReportCount() {
		UUID team = team("Platform", "#123456");
		UUID role = role("Engineer");
		UUID director = person("Director", "DIRECTOR@Example.com", null, null, null, null);
		UUID manager = person("Manager", "MANAGER@Example.com", director, null, null, null);
		UUID person = person("Ada Lovelace", "ADA@Example.com", manager, team, role, "Partners Ltd");
		UUID report = person("Report", "report@example.com", person, team, null, null);
		person("Second report", "second@example.com", person, null, null, null);
		person("Grandchild", "grandchild@example.com", report, null, null, null);
		jdbc.sql("INSERT INTO app_user_role(user_id, role) VALUES (:id, 'USER'), (:id, 'ADMIN')")
				.param("id", person).update();

		McpPersonView result = oneQuery(() -> repository.findPersonById(person).orElseThrow());

		assertThat(result).isEqualTo(new McpPersonView(person, "Ada Lovelace", "ada@example.com", "Partners Ltd",
				new McpTeamView(team, "Platform", "#123456"), new McpJobRoleView(role, "Engineer"),
				new McpManagerView(manager, "Manager", "manager@example.com"), 2));
		var json = JsonMapper.builder().build().valueToTree(result);
		assertThat(json.size()).isEqualTo(8);
		assertThat(json.get("manager").size()).isEqualTo(3);
		assertThat(json.has("roles")).isFalse();
	}

	@Test
	void includesIncompleteProfilesAndSerializesMissingFieldsAsExplicitNull() {
		UUID id = person("Incomplete", "incomplete@example.com", null, null, null, null);
		jdbc.sql("UPDATE app_user SET position_id = NULL WHERE id = :id").param("id", id).update();
		McpPersonView result = oneQuery(() -> repository.findPersonById(id).orElseThrow());
		assertThat(result).isEqualTo(new McpPersonView(id, "Incomplete", "incomplete@example.com",
				null, null, null, null, 0));
		var json = JsonMapper.builder().build().valueToTree(result);
		for (String field : List.of("supplierName", "team", "jobRole", "manager")) {
			assertThat(json.has(field)).isTrue();
			assertThat(json.get(field).isNull()).isTrue();
		}
		assertThat(repository.searchPeopleByName("incomplete", null, 26).rows()).containsExactly(result);
	}

	@Test
	void findsPeopleAndTeamsByExactNormalizedReferences() {
		UUID team = team("Équipe Platform", "#abcdef");
		team("Équipe Platform Extended", "#ffffff");
		UUID id = person("Ada", "ADA@Example.com", null, team, null, null);
		assertThat(oneQuery(() -> repository.findPersonByEmail("ada@example.com"))).get()
				.extracting(McpPersonView::id).isEqualTo(id);
		assertThat(repository.findPersonByEmail("ada@")).isEmpty();
		assertThat(repository.findPersonById(UUID.randomUUID())).isEmpty();
		assertThat(oneQuery(() -> repository.findTeamsByName("équipe platform")))
				.contains(new McpTeamView(team, "Équipe Platform", "#abcdef"));
		assertThat(oneQuery(() -> repository.findTeamById(team)))
				.contains(new McpTeamView(team, "Équipe Platform", "#abcdef"));
		assertThat(repository.findTeamsByName("platform")).isEmpty();
		assertThat(repository.findTeamById(UUID.randomUUID())).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "%", "_", "!", "%_!", "' OR 1=1 --" })
	void searchesLiteralControlCharactersInNamesEmailsAndMultipleTeams(String literal) {
		UUID firstTeam = team("Équipe " + literal + " East", "#111111");
		UUID secondTeam = team("éQUIPE " + literal + " West", "#222222");
		UUID first = person("Élodie " + literal, "ÉLODIE" + literal + "@example.com", null, firstTeam, null, null);
		UUID second = person("élodie " + literal, "other" + literal + "@example.com", null, secondTeam, null, null);
		person("Ordinary", "ordinary@example.com", null, team("Ordinary", "#333333"), null, null);
		UUID unassigned = person("Unassigned " + literal, "unassigned" + literal + "@example.com",
				null, null, null, null);

		assertThat(oneQuery(() -> repository.searchPeopleByName(escape(literal), null, 26)).rows())
				.extracting(McpPersonView::id).containsExactlyInAnyOrder(first, second, unassigned);
		assertThat(oneQuery(() -> repository.searchPeopleByEmail(escape(literal), null, 26)).rows())
				.extracting(McpPersonView::id).containsExactlyInAnyOrder(first, second, unassigned);
		assertThat(oneQuery(() -> repository.searchPeopleByTeam(escape(literal), null, 26)).rows())
				.extracting(McpPersonView::id).containsExactlyInAnyOrder(first, second).doesNotHaveDuplicates();
		assertThat(repository.searchPeopleByName("ÉLODIE", null, 26).rows())
				.extracting(McpPersonView::id).containsExactlyInAnyOrder(first, second);
		assertThat(repository.searchPeopleByEmail("élodie", null, 26).rows())
				.extracting(McpPersonView::id).containsExactly(first);
		assertThat(repository.searchPeopleByTeam("ÉQUIPE", null, 26).rows())
				.extracting(McpPersonView::id).containsExactlyInAnyOrder(first, second);
	}

	@Test
	void listsOnlyImmediateReportsAndCountsAllAssignedTeamMembers() {
		UUID team = team("Team", "#123456");
		UUID emptyTeam = team("Empty", "#ffffff");
		UUID manager = person("Manager", "manager@example.com", null, null, null, null);
		UUID first = person("Alpha", "alpha@example.com", manager, team, null, null);
		UUID second = person("Beta", "beta@example.com", manager, null, null, null);
		UUID grandchild = person("Gamma", "gamma@example.com", first, team, null, null);
		assertThat(oneQuery(() -> repository.listDirectReports(manager, null, 26)).rows())
				.extracting(McpPersonView::id).containsExactly(first, second);
		assertThat(oneQuery(() -> repository.listTeamMembers(team, null, 26)).rows())
				.extracting(McpPersonView::id).containsExactly(first, grandchild);
		assertThat(oneQuery(() -> repository.countTeamMembers(team))).isEqualTo(2);
		assertThat(repository.countTeamMembers(emptyTeam)).isZero();
		assertThat(repository.listTeamMembers(emptyTeam, null, 26).rows()).isEmpty();
		assertThat(repository.listDirectReports(second, null, 26).rows()).isEmpty();
		assertThat(repository.searchPeopleByName("absent", null, 26).rows()).isEmpty();
		assertThat(repository.searchPeopleByEmail("absent", null, 26).rows()).isEmpty();
		assertThat(repository.searchPeopleByTeam("absent", null, 26).rows()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "name", "email", "team", "reports", "members" })
	void keysetPagesMoreThanOneHundredPeopleWithoutGapsOrDuplicates(String collection) {
		UUID team = team("Équipe %_!", "#123456");
		UUID manager = person("Manager", "manager@example.com", null, null, null, null);
		List<UUID> expected = new ArrayList<>();
		for (int index = 0; index < 137; index++) {
			String name = (index % 2 == 0 ? "Élodie" : "éLODIE") + " %_! " + "%03d".formatted(index / 2);
			expected.add(person(name, "PERSON%03d@example.com".formatted(index), manager, team, null, null));
		}
		List<UUID> actual = new ArrayList<>();
		McpCursor.OrderingKey after = null;
		for (int page = 0; page < 6; page++) {
			McpCursor.OrderingKey boundary = after;
			McpRepositorySlice<McpPersonView> slice = oneQuery(() -> collection(collection, team, manager, boundary, 26));
			List<McpPersonView> rows = slice.rows();
			assertThat(rows).hasSize(page < 5 ? 26 : 12);
			List<McpPersonView> visible = rows.subList(0, Math.min(25, rows.size()));
			actual.addAll(visible.stream().map(McpPersonView::id).toList());
			after = slice.orderingKeys().get(visible.size() - 1);
		}
		assertThat(actual).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
		assertThat(collection(collection, team, manager, after, 26).rows()).isEmpty();
		assertThat(collection(collection, team, manager, null, 101).rows()).hasSize(101);
	}

	@Test
	void personContinuationUsesFoldedEmailThenUuidForEqualNames() {
		UUID first = person("Élodie", "ALPHA@example.com", null, null, null, null);
		UUID second = person("éLODIE", "beta@example.com", null, null, null, null);
		assertThat(repository.searchPeopleByName("élodie", null, 2).rows())
				.extracting(McpPersonView::id).containsExactly(first, second);
		assertThat(repository.searchPeopleByName("élodie",
				new McpCursor.OrderingKey("élodie", "alpha@example.com", new UUID(0, 0)), 2).rows())
				.extracting(McpPersonView::id).containsExactly(first, second);
		assertThat(repository.searchPeopleByName("élodie",
				new McpCursor.OrderingKey("élodie", "alpha@example.com", first), 2).rows())
				.extracting(McpPersonView::id).containsExactly(second);
	}

	@ParameterizedTest
	@ValueSource(strings = { "ΟΣ", "İPEK" })
	void returnsDatabaseFoldedKeysForUnicodePersonAndRoleContinuation(String name) {
		String databaseFolded = jdbc.sql("SELECT LOWER(:name)").param("name", name).query(String.class).single();
		assertThat(databaseFolded).isNotEqualTo(name.toLowerCase(Locale.ROOT));
		UUID role = role(name);
		UUID first = person(name, "ALPHA@example.com", null, null, role, null);
		UUID second = person(name, "BETA@example.com", null, null, role, null);
		McpRepositorySlice<McpPersonView> people = oneQuery(() -> repository.searchPeopleByName(name, null, 1));
		assertThat(people.rows()).extracting(McpPersonView::id).containsExactly(first);
		assertThat(people.orderingKeys()).containsExactly(new McpCursor.OrderingKey(databaseFolded, "alpha@example.com", first));
		assertThat(repository.searchPeopleByName(name, people.orderingKeys().getFirst(), 1).rows())
				.extracting(McpPersonView::id).containsExactly(second);
		McpRepositorySlice<McpJobRoleView> roles = oneQuery(() -> repository.listJobRoles(null, 1));
		assertThat(roles.orderingKeys()).containsExactly(new McpCursor.OrderingKey(databaseFolded, name, role));
		assertThat(repository.listJobRoles(roles.orderingKeys().getFirst(), 1).rows()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "ÉQUIPE", "ΟΣ", "İPEK" })
	void exactTeamLookupFoldsBothSidesInPostgreSql(String name) {
		UUID team = team(name, "#123456");
		assertThat(oneQuery(() -> repository.findTeamsByName(name)))
				.contains(new McpTeamView(team, name, "#123456"));
	}

	@Test
	void pagesAllJobRolesIncludingUnusedRolesWithExactNameAndUuidContinuation() {
		assertThat(repository.listJobRoles(null, 26).rows()).isEmpty();
		UUID alpha = role("Analyst");
		UUID beta = role("engineer");
		UUID gamma = role("Écrivain");
		person("Assigned", "assigned@example.com", null, null, beta, null);
		assertThat(oneQuery(() -> repository.listJobRoles(null, 2)).rows())
				.containsExactly(new McpJobRoleView(alpha, "Analyst"), new McpJobRoleView(beta, "engineer"));
		assertThat(repository.listJobRoles(new McpCursor.OrderingKey("engineer", "engineer", beta), 2).rows())
				.containsExactly(new McpJobRoleView(gamma, "Écrivain"));
		assertThat(repository.listJobRoles(new McpCursor.OrderingKey("analyst", "Analyst", new UUID(0, 0)), 1).rows())
				.containsExactly(new McpJobRoleView(alpha, "Analyst"));
		assertThat(repository.listJobRoles(new McpCursor.OrderingKey("écrivain", "Écrivain", gamma), 2).rows()).isEmpty();
	}

	@Test
	void reportingChainStartsAtRequestedPersonAndUsesOneRecursiveQuery() {
		UUID root = person("Zulu Root", "root@example.com", null, null, null, null);
		UUID manager = person("Beta Manager", "manager@example.com", root, null, null, null);
		UUID leaf = person("Alpha Leaf", "leaf@example.com", manager, null, null, null);
		McpReportingChainRead chain = oneQuery(() -> repository.reportingChain(leaf, 1_000));
		assertThat(SqlCapture.statements.get().getFirst().stripLeading()).startsWithIgnoringCase("WITH RECURSIVE");
		assertThat(chain.people()).extracting(McpPersonView::id).containsExactly(leaf, manager, root);
		assertThat(chain.people()).extracting(McpPersonView::directReportCount).containsExactly(0L, 1L, 1L);
		assertHealthy(chain);
		assertThat(repository.reportingChain(root, 1_000).people()).extracting(McpPersonView::id).containsExactly(root);
		McpReportingChainRead missing = repository.reportingChain(UUID.randomUUID(), 1_000);
		assertThat(missing.people()).isEmpty();
		assertHealthy(missing);
	}

	@Test
	void detectsSelfAndLongerCyclesWithoutRepeatingPeople() {
		UUID first = person("First", "first@example.com", null, null, null, null);
		UUID second = person("Second", "second@example.com", first, null, null, null);
		setManager(first, second);
		McpReportingChainRead cycle = oneQuery(() -> repository.reportingChain(second, 1_000));
		assertThat(cycle.people()).extracting(McpPersonView::id).containsExactly(second, first);
		assertThat(cycle.cycleDetected()).isTrue();
		assertThat(cycle.danglingManager()).isFalse();
		assertThat(cycle.limitExceeded()).isFalse();
		jdbc.sql("ALTER TABLE org_position DROP CONSTRAINT ck_org_position_not_own_manager").update();
		setManager(first, first);
		assertThat(repository.reportingChain(first, 1_000).cycleDetected()).isTrue();
		assertThat(repository.reportingChain(first, 1_000).people()).hasSize(1);
	}

	@Test
	void distinguishesDanglingManagerFromACompleteChain() {
		UUID manager = person("Manager", "manager@example.com", null, null, null, null);
		UUID leaf = person("Leaf", "leaf@example.com", manager, null, null, null);
		// Transaction rollback restores the constraint after deliberately corrupting this fixture.
		jdbc.sql("ALTER TABLE org_position DROP CONSTRAINT fk_org_position_manager").update();
		jdbc.sql("UPDATE org_position SET manager_position_id = :missing WHERE id = :id")
				.param("missing", UUID.randomUUID()).param("id", positionOf(manager)).update();
		McpReportingChainRead result = oneQuery(() -> repository.reportingChain(leaf, 1_000));
		assertThat(result.people()).extracting(McpPersonView::id).containsExactly(leaf, manager);
		assertThat(result.danglingManager()).isTrue();
		assertThat(result.cycleDetected()).isFalse();
		assertThat(result.limitExceeded()).isFalse();
	}

	@Test
	void boundsChainsToOneThousandAndOneRowsAndDistinguishesExactLimit() {
		List<UUID> chain = new ArrayList<>();
		UUID manager = null;
		for (int index = 0; index < 1_002; index++) {
			manager = person("Person " + index, "chain" + index + "@example.com", manager, null, null, null);
			chain.add(manager);
		}
		McpReportingChainRead exact = oneQuery(() -> repository.reportingChain(chain.get(999), 1_000));
		assertThat(exact.people()).hasSize(1_000);
		assertHealthy(exact);
		McpReportingChainRead over = oneQuery(() -> repository.reportingChain(chain.get(1_000), 1_000));
		assertThat(over.people()).hasSize(1_001);
		assertThat(over.limitExceeded()).isTrue();
		assertThat(over.cycleDetected()).isFalse();
		assertThat(over.danglingManager()).isFalse();
		McpReportingChainRead bounded = oneQuery(() -> repository.reportingChain(chain.get(1_001), Integer.MAX_VALUE));
		assertThat(bounded.people()).hasSize(1_001);
		assertThat(bounded.limitExceeded()).isTrue();
		assertThat(repository.reportingChain(chain.get(5), 3).people()).hasSize(4);
		assertThat(repository.reportingChain(chain.get(5), 3).limitExceeded()).isTrue();
	}

	@Test
	void pageOmitsAbsentCursorAndTeamSizeRetainsItsTeam() {
		var mapper = JsonMapper.builder().build();
		var emptyPage = mapper.valueToTree(new McpPage<McpPersonView>(List.of(), false, null));
		assertThat(emptyPage.has("nextCursor")).isFalse();
		assertThat(emptyPage.get("items").isArray()).isTrue();
		assertThat(emptyPage.get("hasMore").asBoolean()).isFalse();
		assertThat(mapper.valueToTree(new McpPage<>(List.of("item"), true, "opaque")).get("nextCursor").asString())
				.isEqualTo("opaque");
		McpTeamView team = new McpTeamView(UUID.randomUUID(), "Empty", "#ffffff");
		assertThat(mapper.valueToTree(new McpTeamSizeView(team, 0)).get("team").get("name").asString())
				.isEqualTo("Empty");
	}

	@Test
	void installsPositionJoinAndPeopleOrderingIndexes() {
		List<String> definitions = jdbc.sql("""
				SELECT indexdef FROM pg_indexes
				WHERE tablename IN ('app_user', 'org_position')
				""").query(String.class).list();
		assertThat(definitions).anySatisfy(def -> assertThat(def).contains("ix_app_user_mcp_person_order", "lower((full_name)", "lower((email)", ", id)"));
		assertThat(definitions).anySatisfy(def -> assertThat(def).contains("ix_app_user_mcp_position_order", "(position_id, lower("));
		assertThat(definitions).anySatisfy(def -> assertThat(def).contains("ux_app_user_position_id", "UNIQUE", "(position_id)"));
		assertThat(definitions).anySatisfy(def -> assertThat(def).contains("ix_org_position_manager_order", "(manager_position_id, id)"));
		assertThat(definitions).anySatisfy(def -> assertThat(def).contains("ix_org_position_team_order", "(team_id, id)"));
	}

	@Test
	void vacanciesExcludeReportsAndMembersAndStopTheChainAtTheFirstVacantManager() {
		UUID team = team("Vacancy Team", "#123456");
		UUID root = person("Root", "root@example.com", null, team, null, null);
		UUID vacancy = position(positionOf(root), team, fixtureRole());
		UUID manager = person("Manager", "manager@example.com", null, team, null, null);
		jdbc.sql("UPDATE org_position SET manager_position_id = :vacancy WHERE id = :id")
				.param("vacancy", vacancy).param("id", positionOf(manager)).update();
		UUID leaf = person("Leaf", "leaf@example.com", manager, team, null, null);
		position(positionOf(manager), team, fixtureRole());

		McpPersonView managerView = oneQuery(() -> repository.findPersonById(manager).orElseThrow());
		assertThat(managerView.manager()).isNull();
		assertThat(managerView.directReportCount()).isEqualTo(1);
		assertThat(repository.findPersonById(vacancy)).isEmpty();
		assertThat(oneQuery(() -> repository.listDirectReports(root, null, 26)).rows()).isEmpty();
		assertThat(repository.findPersonById(root).orElseThrow().directReportCount()).isZero();
		assertThat(oneQuery(() -> repository.listDirectReports(manager, null, 26)).rows())
				.extracting(McpPersonView::id).containsExactly(leaf);
		assertThat(oneQuery(() -> repository.listTeamMembers(team, null, 26)).rows())
				.extracting(McpPersonView::id).containsExactly(leaf, manager, root);
		assertThat(oneQuery(() -> repository.countTeamMembers(team))).isEqualTo(3);
		McpReportingChainRead chain = oneQuery(() -> repository.reportingChain(leaf, 1_000));
		assertThat(chain.people()).extracting(McpPersonView::id).containsExactly(leaf, manager);
		assertHealthy(chain);
		assertThat(repository.reportingChain(manager, 1_000).people()).containsExactly(managerView);
	}

	private McpRepositorySlice<McpPersonView> collection(String collection, UUID team, UUID manager,
			McpCursor.OrderingKey after, int fetchSize) {
		return switch (collection) {
			case "name" -> repository.searchPeopleByName(escape("ÉLODIE %_!"), after, fetchSize);
			case "email" -> repository.searchPeopleByEmail("PERSON", after, fetchSize);
			case "team" -> repository.searchPeopleByTeam(escape("équipe %_!"), after, fetchSize);
			case "reports" -> repository.listDirectReports(manager, after, fetchSize);
			case "members" -> repository.listTeamMembers(team, after, fetchSize);
			default -> throw new AssertionError(collection);
		};
	}

	private <T> T oneQuery(Supplier<T> read) {
		int previousStatements = SqlCapture.statements.get().size();
		T result = read.get();
		assertThat(SqlCapture.statements.get()).hasSize(previousStatements + 1);
		return result;
	}

	private static String escape(String literal) {
		return literal.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	private static void assertHealthy(McpReportingChainRead result) {
		assertThat(result.cycleDetected()).isFalse();
		assertThat(result.danglingManager()).isFalse();
		assertThat(result.limitExceeded()).isFalse();
	}

	private UUID team(String name, String colour) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO team(id, name, colour) VALUES (:id, :name, :colour)")
				.param("id", id).param("name", name).param("colour", colour).update();
		return id;
	}

	private UUID role(String name) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO job_role(id, name) VALUES (:id, :name)")
				.param("id", id).param("name", name).update();
		return id;
	}

	private UUID person(String name, String email, UUID manager, UUID team, UUID role, String supplier) {
		UUID id = UUID.randomUUID();
		UUID position = position(manager == null ? null : positionOf(manager), team, role == null ? fixtureRole() : role);
		jdbc.sql("""
				INSERT INTO app_user(id, full_name, email, position_id, supplier_name, onboarding_state)
				VALUES (:id, :name, :email, :position, :supplier, :state)
				""").param("id", id).param("name", name).param("email", email).param("position", position)
				.param("supplier", supplier).param("state", role == null ? "PROVISIONED" : "COMPLETE").update();
		return id;
	}

	private UUID fixtureRole() {
		UUID id = new UUID(0, 1);
		jdbc.sql("INSERT INTO job_role(id, name) VALUES (:id, 'Fixture Role') ON CONFLICT DO NOTHING").param("id", id).update();
		return id;
	}

	private UUID position(UUID manager, UUID team, UUID role) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO org_position(id, manager_position_id, team_id, job_role_id) VALUES (:id, :manager, :team, :role)")
				.param("id", id).param("manager", manager).param("team", team).param("role", role).update();
		return id;
	}

	private UUID positionOf(UUID person) {
		return jdbc.sql("SELECT position_id FROM app_user WHERE id = :id").param("id", person).query(UUID.class).single();
	}

	private void setManager(UUID person, UUID manager) {
		jdbc.sql("UPDATE org_position SET manager_position_id = :manager WHERE id = :id")
				.param("manager", positionOf(manager)).param("id", positionOf(person)).update();
	}

	public static class SqlCapture implements StatementInspector {
		static final ThreadLocal<List<String>> statements = ThreadLocal.withInitial(ArrayList::new);

		@Override
		public String inspect(String sql) {
			statements.get().add(sql);
			return sql;
		}
	}
}

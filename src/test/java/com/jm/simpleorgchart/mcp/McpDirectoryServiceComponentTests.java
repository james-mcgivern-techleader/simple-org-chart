package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;

import java.sql.Connection;
import java.util.Base64;
import java.util.UUID;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.orgimport.OrganisationDataSnapshotReader;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.team.TeamRepository;

@DataJpaTest(properties = {
		"app.mcp.enabled=true",
		"app.mcp.cursor-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
		"app.mcp.clients[0].id=codex",
		"app.mcp.clients[0].token-digest=sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
		"app.mcp.clients[0].enabled=true"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({ McpDirectoryService.class, McpDirectoryRepositoryImpl.class, McpServerConfiguration.class,
		ApplicationSetupService.class, OrganisationWriteGuard.class, OrganisationDataSnapshotReader.class, TeamService.class,
        com.jm.simpleorgchart.history.OrganisationHistoryRecorder.class,
        com.jm.simpleorgchart.history.OrganisationHistoryStore.class,
        com.jm.simpleorgchart.history.OrganisationBaselineService.class,
        com.jm.simpleorgchart.history.OrganisationHistoryStateReader.class,
        com.jm.simpleorgchart.history.OrganisationHistoryStateCodec.class,
        com.jm.simpleorgchart.history.OrganisationHistoryBlobStore.class,
        com.jm.simpleorgchart.history.OrganisationHistoryCheckpointService.class,
        McpDirectoryServiceComponentTests.HistoryConfiguration.class,
        com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class, com.jm.simpleorgchart.directory.DirectorySearchProjector.class })
@ConfiguredApplicationTest
class McpDirectoryServiceComponentTests extends PostgresIntegrationTest {
	@org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
	static class HistoryConfiguration {
		@org.springframework.context.annotation.Bean java.time.Clock historyClock() { return java.time.Clock.systemUTC(); }
		@org.springframework.context.annotation.Bean tools.jackson.databind.json.JsonMapper historyJsonMapper() { return tools.jackson.databind.json.JsonMapper.builder().build(); }
	}

	@Autowired private McpDirectoryService service;
	@Autowired private JdbcClient jdbc;
	@Autowired private DataSource dataSource;
	@Autowired private TeamService teams;
	@Autowired private TeamRepository teamRepository;
	@MockitoSpyBean private McpDirectoryRepositoryImpl repository;

	@ParameterizedTest
	@ValueSource(strings = { "Platform  Core", "Platform\tCore", "\u00a0Platform\u2003Core\u202f" })
	void ordinaryStoredTeamNamesResolveByReturnedAndNormalizedName(String storedName) {
		var team = teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),storedName, "#123456");
		teamRepository.flush();
		UUID member = person("Member", "member@example.com", null, team.getId());
		var returnedTeam = service.getPersonById(member.toString()).team();
		assertThat(repository.findTeamsByName("\u0085pLATFORM\tCore\u00a0")).containsExactly(returnedTeam);
		for (String name : java.util.List.of(returnedTeam.name(), "  pLATFORM Core  ")) {
			assertThat(service.listTeamMembers(null, name, null, null).items())
					.extracting(McpPersonView::id).containsExactly(member);
			assertThat(service.getTeamSize(null, name)).isEqualTo(new McpTeamSizeView(returnedTeam, 1));
		}
	}

	@Test
	void normalizedTeamNamesPreserveUnicodeForPostgresCaseFolding() {
		var team = teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"ΟΣ  Core", "#123456");
		teamRepository.flush();
		UUID member = person("Member", "member@example.com", null, team.getId());
		assertThat(service.listTeamMembers(null, "ΟΣ Core", null, null).items())
				.extracting(McpPersonView::id).containsExactly(member);
		assertThat(service.getTeamSize(null, "οσ core").team().id()).isEqualTo(team.getId());
	}

	@ParameterizedTest
	@ValueSource(strings = { "list_team_members", "get_team_size" })
	void ambiguousOrdinaryTeamNamesRequireAnIdWithoutLeakingNames(String tool) {
		var spaced = teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Platform  Core", "#123456");
		var single = teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Platform Core", "#abcdef");
		teamRepository.flush();
		UUID member = person("Member", "member@example.com", null, spaced.getId());
		for (String name : java.util.List.of(spaced.getName(), single.getName(), " PLATFORM\tCORE ")) {
			assertThatThrownBy(() -> {
				if (tool.equals("list_team_members")) service.listTeamMembers(null, name, null, null);
				else service.getTeamSize(null, name);
			}).isInstanceOfSatisfying(McpToolException.class, exception -> {
				assertThat(exception.code()).isEqualTo(McpErrorCode.INVALID_ARGUMENT);
				assertThat(exception.getMessage()).contains("teamId").doesNotContain("Platform", "Core", name);
			});
		}
		assertThat(service.listTeamMembers(spaced.getId().toString(), null, null, null).items())
				.extracting(McpPersonView::id).containsExactly(member);
		assertThat(service.listTeamMembers(single.getId().toString(), null, null, null).items()).isEmpty();
		assertThat(service.getTeamSize(spaced.getId().toString(), null).size()).isEqualTo(1);
		assertThat(service.getTeamSize(single.getId().toString(), null).size()).isZero();
	}

	@Test
	void allTenMethodsUseRealQueriesAndRetainIncompleteProfilesAndUnusedRoles() {
		UUID team = team("Équipe Platform");
		UUID otherTeam = team("Équipe Support");
		UUID role = UUID.randomUUID();
		jdbc.sql("INSERT INTO job_role(id, name) VALUES (:id, 'Unused Role')").param("id", role).update();
		UUID root = person("Director", "director@example.com", null, null);
		UUID member = person("Ada", "ada@example.com", root, team);
		UUID second = person("Ada Second", "second@example.com", root, otherTeam);
		McpPersonView person = service.getPersonById(member.toString());
		assertThat(person.jobRole()).isEqualTo(new McpJobRoleView(new UUID(0, 1), "Fixture Role"));
		assertThat(person.supplierName()).isNull();
		assertThat(service.getPersonByEmail(" ADA@EXAMPLE.COM ")).isEqualTo(person);
		assertThat(service.searchPeopleByName("Ada", null, null).items()).extracting(McpPersonView::id).containsExactly(member, second);
		assertThat(service.searchPeopleByEmail("ADA@", null, null).items()).extracting(McpPersonView::id).containsExactly(member);
		assertThat(service.searchPeopleByTeam("éQUIPE", null, null).items()).extracting(McpPersonView::id).containsExactly(member, second);
		assertThat(service.listDirectReports(root.toString(), null, null, null).items()).extracting(McpPersonView::id).containsExactly(member, second);
		assertThat(service.listDirectReports(member.toString(), null, null, null).items()).isEmpty();
		assertThat(service.getReportingChain(member.toString(), null)).extracting(McpPersonView::id).containsExactly(member, root);
		assertThat(service.getReportingChain(null, "director@example.com")).extracting(McpPersonView::id).containsExactly(root);
		assertThat(service.listTeamMembers(null, "  éQUIPE\tPlatform  ", null, null).items()).containsExactly(person);
		assertThat(service.getTeamSize(team.toString(), null)).isEqualTo(new McpTeamSizeView(person.team(), 1));
		assertThat(service.listAllJobRoles(null, null).items()).containsExactly(new McpJobRoleView(new UUID(0, 1), "Fixture Role"), new McpJobRoleView(role, "Unused Role"));
	}

	@Test
	void vacantIntermediateManagerStopsPeopleChainAndDoesNotCountAsAMemberOrReport() {
		UUID team = team("Vacancy Team");
		UUID root = person("Root", "root@example.com", null, team);
		UUID manager = person("Manager", "manager@example.com", root, team);
		UUID leaf = person("Leaf", "leaf@example.com", manager, team);
		jdbc.sql("DELETE FROM app_user WHERE id = :id").param("id", manager).update();
		assertThat(service.getPersonById(leaf.toString()).manager()).isNull();
		assertThat(service.getReportingChain(leaf.toString(), null)).extracting(McpPersonView::id).containsExactly(leaf);
		assertThat(service.getPersonById(root.toString()).directReportCount()).isZero();
		assertThat(service.listDirectReports(root.toString(), null, null, null).items()).isEmpty();
		assertThat(service.listTeamMembers(team.toString(), null, null, null).items())
				.extracting(McpPersonView::id).containsExactly(leaf, root);
		assertThat(service.getTeamSize(team.toString(), null).size()).isEqualTo(2);
	}

	@Test
	void unicodeAndLiteralSearchesContinueUsingDatabaseOrderingKeys() {
		UUID team = team("ΟΣ %_! Team");
		UUID first = person("ΟΣ %_!", "a@example.com", null, team);
		UUID second = person("ΟΣ %_!", "b@example.com", null, team);
		McpPage<McpPersonView> page = service.searchPeopleByName("ΟΣ %_!", 1, null);
		assertThat(page.items()).extracting(McpPersonView::id).containsExactly(first);
		assertThat(page.hasMore()).isTrue();
		McpPage<McpPersonView> last = service.searchPeopleByName("ΟΣ %_!", 1, page.nextCursor());
		assertThat(last.items()).extracting(McpPersonView::id).containsExactly(second);
		assertThat(last.hasMore()).isFalse();
		assertThat(last.nextCursor()).isNull();
		assertThat(service.listTeamMembers(null, "ΟΣ %_! Team", null, null).items()).hasSize(2);
		assertThat(service.searchPeopleByTeam("ΟΣ %_!", null, null).items()).hasSize(2);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void committedRevisionChangeDuringInitialPageDiscardsRowsInsideReadOnlyTransaction() {
		doAnswer(invocation -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
			assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
			Object result = invocation.callRealMethod();
			try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				assertThat(connection.getAutoCommit()).isTrue();
				statement.executeUpdate("UPDATE application_setup SET organisation_revision = organisation_revision + 1 WHERE id = 1");
			}
			return result;
		}).when(repository).listJobRoles(any(), anyInt());
		assertThatThrownBy(() -> service.listAllJobRoles(null, null)).isInstanceOfSatisfying(McpToolException.class,
				exception -> assertThat(exception.code()).isEqualTo(McpErrorCode.STALE_CURSOR));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void committedChangeBetweenTeamMetadataAndCountDiscardsMixedSnapshot() {
		UUID team = team("Snapshot Team");
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				statement.executeUpdate("UPDATE application_setup SET organisation_revision = organisation_revision + 1 WHERE id = 1");
			}
			return result;
		}).when(repository).countTeamMembers(team);
		assertThatThrownBy(() -> service.getTeamSize(team.toString(), null)).isInstanceOfSatisfying(McpToolException.class,
				exception -> assertThat(exception.code()).isEqualTo(McpErrorCode.STALE_CURSOR));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void committedChangeAfterResolvingPersonDiscardsReportingChain() {
		UUID person = person("Snapshot Person", "snapshot@example.com", null, null);
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				statement.executeUpdate("UPDATE application_setup SET organisation_revision = organisation_revision + 1 WHERE id = 1");
			}
			return result;
		}).when(repository).reportingChain(person, 1_000);
		assertThatThrownBy(() -> service.getReportingChain(null, "snapshot@example.com"))
				.isInstanceOfSatisfying(McpToolException.class,
						exception -> assertThat(exception.code()).isEqualTo(McpErrorCode.STALE_CURSOR));
	}

	@Test
	void productionCodecWiringIsConditionalAndConfiguredKeyIsUsable() {
		new ApplicationContextRunner().withUserConfiguration(McpServerConfiguration.class).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(McpCursorCodec.class);
		});
		String key = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
		new ApplicationContextRunner().withUserConfiguration(McpServerConfiguration.class)
				.withPropertyValues("app.mcp.enabled=true", "app.mcp.cursor-encryption-key=" + key,
						"app.mcp.cursor-ttl=1m", "app.mcp.clients[0].id=test",
						"app.mcp.clients[0].token-digest=sha256:" + "a".repeat(64), "app.mcp.clients[0].enabled=true")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context).hasSingleBean(McpCursorCodec.class);
					McpCursor cursor = new McpCursor("tool", "a".repeat(64), 1, 0,
							new McpCursor.OrderingKey("name", "email", UUID.randomUUID()));
					McpCursorCodec codec = context.getBean(McpCursorCodec.class);
					assertThat(codec.decode(codec.encode(cursor), "tool", "a".repeat(64), 1, 0)).isEqualTo(cursor);
				});
	}

	private UUID team(String name) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO team(id, name, colour) VALUES (:id, :name, '#123456')").param("id", id).param("name", name).update();
		return id;
	}

	private UUID person(String name, String email, UUID manager, UUID team) {
		UUID id = UUID.randomUUID();
		UUID position = UUID.randomUUID();
		jdbc.sql("INSERT INTO job_role(id, name) VALUES (:id, 'Fixture Role') ON CONFLICT DO NOTHING").param("id", new UUID(0, 1)).update();
		jdbc.sql("INSERT INTO org_position(id, manager_position_id, team_id, job_role_id) VALUES (:id, (SELECT position_id FROM app_user WHERE id = :manager), :team, :role)")
				.param("id", position).param("manager", manager).param("team", team).param("role", new UUID(0, 1)).update();
		jdbc.sql("INSERT INTO app_user(id, full_name, email, position_id, onboarding_state) VALUES (:id, :name, :email, :position, 'PROVISIONED')")
				.param("id", id).param("name", name).param("email", email).param("position", position).update();
		return id;
	}
}

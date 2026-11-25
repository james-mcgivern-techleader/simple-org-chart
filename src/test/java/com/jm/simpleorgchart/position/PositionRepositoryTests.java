package com.jm.simpleorgchart.position;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class PositionRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private PositionRepository repository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcClient jdbcClient;

	@Autowired
	private DataSource dataSource;

	@Test
	void persistsRequiredRoleOptionalTeamAndManager() {
		JobRole managerRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineering Manager"));
		JobRole engineerRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		Position manager = repository.saveAndFlush(Position.create(null, null, managerRole));
		Position report = repository.saveAndFlush(Position.create(manager.getId(), team.getId(), engineerRole));
		entityManager.clear();

		Position restoredManager = repository.findById(manager.getId()).orElseThrow();
		Position restoredReport = repository.findById(report.getId()).orElseThrow();

		assertThat(restoredManager.getManagerPositionId()).isNull();
		assertThat(restoredManager.getTeamId()).isNull();
		assertThat(restoredManager.getJobRole().getId()).isEqualTo(managerRole.getId());
		assertThat(restoredReport.getManagerPositionId()).isEqualTo(manager.getId());
		assertThat(restoredReport.getTeamId()).isEqualTo(team.getId());
		assertThat(restoredReport.getJobRole().getId()).isEqualTo(engineerRole.getId());
		assertThat(restoredReport.getJobRole().getName()).isEqualTo("Engineer");
		assertThat(restoredReport.getVersion()).isZero();
	}

	@Test
	void listsPositionsInIdentifierOrder() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		repository.saveAllAndFlush(List.of(
				Position.create(null, null, role),
				Position.create(null, null, role),
				Position.create(null, null, role)));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(Position::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void databaseRejectsMissingRole() {
		assertThatThrownBy(() -> jdbcClient.sql("""
				INSERT INTO org_position (id, manager_position_id, team_id, job_role_id)
				VALUES (:id, NULL, NULL, NULL)
				""")
				.param("id", UUID.randomUUID())
				.update())
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "job_role_id")).isTrue());
	}

	@Test
	void databaseRejectsUnknownReferences() throws SQLException {
		UUID roleId = UUID.randomUUID();
		insertJobRole(roleId);
		try {
			assertInsertFailsWithConstraint(
					UUID.randomUUID(), UUID.randomUUID(), null, roleId, "fk_org_position_manager");
			assertInsertFailsWithConstraint(
					UUID.randomUUID(), null, UUID.randomUUID(), roleId, "fk_org_position_team");
			assertInsertFailsWithConstraint(
					UUID.randomUUID(), null, null, UUID.randomUUID(), "fk_org_position_job_role");
		}
		finally {
			deleteJobRole(roleId);
		}
	}

	@Test
	void databaseRejectsSelfManager() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		UUID positionId = UUID.randomUUID();

		assertThatThrownBy(() -> jdbcClient.sql("""
				INSERT INTO org_position (id, manager_position_id, team_id, job_role_id)
				VALUES (:id, :id, NULL, :jobRoleId)
				""")
				.param("id", positionId)
				.param("jobRoleId", role.getId())
				.update())
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(
						exception, "ck_org_position_not_own_manager")).isTrue());
	}

	private void insertJobRole(UUID roleId) throws SQLException {
		try (Connection connection = dataSource.getConnection();
				PreparedStatement statement = connection.prepareStatement(
						"INSERT INTO job_role (id, name) VALUES (?, ?)")) {
			statement.setObject(1, roleId);
			statement.setString(2, "Foreign key test " + roleId);
			statement.executeUpdate();
		}
	}

	private void deleteJobRole(UUID roleId) throws SQLException {
		try (Connection connection = dataSource.getConnection();
				PreparedStatement statement = connection.prepareStatement(
						"DELETE FROM job_role WHERE id = ?")) {
			statement.setObject(1, roleId);
			statement.executeUpdate();
		}
	}

	private void assertInsertFailsWithConstraint(
			UUID id,
			UUID managerPositionId,
			UUID teamId,
			UUID jobRoleId,
			String constraintName) {
		assertThatThrownBy(() -> insertPosition(id, managerPositionId, teamId, jobRoleId))
				.isInstanceOf(SQLException.class)
				.hasMessageContaining(constraintName);
	}

	private void insertPosition(UUID id, UUID managerPositionId, UUID teamId, UUID jobRoleId)
			throws SQLException {
		try (Connection connection = dataSource.getConnection();
				PreparedStatement statement = connection.prepareStatement("""
						INSERT INTO org_position (id, manager_position_id, team_id, job_role_id)
						VALUES (?, ?, ?, ?)
						""")) {
			statement.setObject(1, id);
			statement.setObject(2, managerPositionId);
			statement.setObject(3, teamId);
			statement.setObject(4, jobRoleId);
			statement.executeUpdate();
		}
	}

	private static boolean causeContains(Throwable throwable, String value) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}
}

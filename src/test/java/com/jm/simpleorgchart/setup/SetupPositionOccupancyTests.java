package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, job_role_id = NULL, team_id = NULL, "
				+ "step = 'UNCLAIMED', organisation_revision = 0 WHERE id = 1",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SetupPositionOccupancyTests extends PostgresIntegrationTest {

	@Autowired SetupWorkflowService workflow;
	@Autowired UserRepository users;
	@Autowired PositionRepository positions;
	@Autowired JobRoleRepository jobRoles;
	@Autowired TeamRepository teams;
	@Autowired JdbcTemplate jdbc;

	@Test
	void completingSetupCreatesExactlyOneOccupiedRootFromTheSelectedCatalogueValues() {
		JobRole role = jobRoles.saveAndFlush(JobRole.create("Owner"));
		Team team = teams.saveAndFlush(Team.create("Leadership", "#123456"));
		User owner = users.saveAndFlush(User.provision(
				"Owner", EmailAddress.of("owner@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
		jdbc.update("""
				UPDATE application_setup
				SET owner_user_id = ?, job_role_id = ?, team_id = ?, step = 'PROFILE'
				WHERE id = 1
				""", owner.getId(), role.getId(), team.getId());

		SetupStatus status = workflow.completeProfile(owner.getId(), new UserProfileCommand(
				"Configured Owner", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null));

		User restored = users.findById(owner.getId()).orElseThrow();
		Position root = positions.findById(restored.getPositionId()).orElseThrow();
		assertThat(status.step()).isEqualTo(SetupStep.COMPLETE);
		assertThat(positions.count()).isEqualTo(1);
		assertThat(root.getManagerPositionId()).isNull();
		assertThat(root.getTeamId()).isEqualTo(team.getId());
		assertThat(root.getJobRole().getId()).isEqualTo(role.getId());
	}
}

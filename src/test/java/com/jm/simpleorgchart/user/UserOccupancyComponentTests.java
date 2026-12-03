package com.jm.simpleorgchart.user;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionOccupiedException;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.position.PositionReportingCycleException;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamRepository;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserOccupancyComponentTests extends PostgresIntegrationTest {

	@Autowired UserRepository users;
	@Autowired PositionRepository positions;
	@Autowired PositionService positionService;
	@Autowired UserService userService;
	@Autowired UserProfileService profileService;
	@Autowired JobRoleRepository jobRoles;
	@Autowired TeamRepository teams;
	@Autowired JdbcTemplate jdbc;

	@Test
	void persistenceAllowsOnlyProvisionedUsersWithoutAPositionAndOnlyOneOccupantPerPosition() {
		JobRole role = role("Engineer");
		Position position = position(null, null, role);
		User provisioned = users.saveAndFlush(User.provision(
				"Provisioned", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));
		User first = users.saveAndFlush(User.create(
				"First", EmailAddress.of("first@example.com"), position.getId(), null, Set.of(UserRole.USER)));

		assertThat(provisioned.getPositionId()).isNull();
		assertThat(first.getPositionId()).isEqualTo(position.getId());
		assertThatThrownBy(() -> jdbc.update(
				"UPDATE app_user SET position_id = NULL WHERE id = ?", first.getId()))
				.satisfies(error -> assertThat(causeContains(error, "ck_app_user_position_required")).isTrue());
		assertThatThrownBy(() -> users.saveAndFlush(User.create(
				"Second", EmailAddress.of("second@example.com"), position.getId(), null, Set.of(UserRole.USER))))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(error -> assertThat(causeContains(error, "ux_app_user_position_id")).isTrue());
	}

	@Test
	void assignmentIsIdempotentAndMovingOrDeletingAnOccupantPreservesBothPositionsAndReports() {
		JobRole role = role("Engineer");
		Position former = position(null, null, role);
		Position report = position(former.getId(), null, role);
		Position destination = position(null, null, role);
		User user = users.saveAndFlush(User.create(
				"Person", EmailAddress.of("person@example.com"), former.getId(), null, Set.of(UserRole.USER)));
		long before = revision();

		userService.assignPosition(administrator(), user.getId(), former.getId());

		assertThat(revision()).isEqualTo(before);
		userService.assignPosition(administrator(), user.getId(), destination.getId());
		assertThat(users.findById(user.getId()).orElseThrow().getPositionId()).isEqualTo(destination.getId());
		assertThat(positions.findById(former.getId())).isPresent();
		assertThat(positions.findById(report.getId()).orElseThrow().getManagerPositionId()).isEqualTo(former.getId());

		userService.delete(administrator(UUID.randomUUID()), user.getId());

		assertThat(users.findById(user.getId())).isEmpty();
		assertThat(positions.findById(destination.getId())).isPresent();
		assertThat(positions.findById(report.getId()).orElseThrow().getManagerPositionId()).isEqualTo(former.getId());
	}

	@Test
	void assigningAnOccupiedPositionChangesNeitherUserNorRevision() {
		JobRole role = role("Engineer");
		Position firstPosition = position(null, null, role);
		Position secondPosition = position(null, null, role);
		User first = users.saveAndFlush(User.create(
				"First", EmailAddress.of("first@example.com"), firstPosition.getId(), null, Set.of(UserRole.USER)));
		User second = users.saveAndFlush(User.create(
				"Second", EmailAddress.of("second@example.com"), secondPosition.getId(), null, Set.of(UserRole.USER)));
		long before = revision();

		assertThatThrownBy(() -> userService.assignPosition(administrator(), second.getId(), firstPosition.getId()))
				.isInstanceOf(PositionOccupiedException.class);

		assertThat(users.findById(first.getId()).orElseThrow().getPositionId()).isEqualTo(firstPosition.getId());
		assertThat(users.findById(second.getId()).orElseThrow().getPositionId()).isEqualTo(secondPosition.getId());
		assertThat(revision()).isEqualTo(before);
	}

	@Test
	void firstProfileCompletionCreatesOneOccupiedPositionAndLaterUpdatesPreserveItsIdentity() {
		JobRole initialRole = role("Engineer");
		JobRole replacementRole = role("Principal Engineer");
		Team team = teams.saveAndFlush(Team.create("Platform", "#123456"));
		Position manager = position(null, team.getId(), initialRole);
		User user = users.saveAndFlush(User.provision(
				"Provisioned", EmailAddress.of("person@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));

		UserProfileResponse completed = profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand(
				"Completed Person", manager.getId(), team.getId(), initialRole.getId(), " Supplier "));

		UUID positionId = completed.positionId();
		assertThat(positionId).isNotNull();
		assertThat(completed.managerPositionId()).isEqualTo(manager.getId());
		assertThat(completed.teamId()).isEqualTo(team.getId());
		assertThat(completed.jobRoleId()).isEqualTo(initialRole.getId());
		assertThat(completed.supplierName()).isEqualTo("Supplier");
		assertThat(positions.count()).isEqualTo(2);
		assertThat(users.findByPositionId(positionId)).map(User::getId).contains(user.getId());

		UserProfileResponse updated = profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand(
				"Updated Person", null, null, replacementRole.getId(), null));

		assertThat(updated.positionId()).isEqualTo(positionId);
		assertThat(updated.managerPositionId()).isNull();
		assertThat(updated.teamId()).isNull();
		assertThat(updated.jobRoleId()).isEqualTo(replacementRole.getId());
		assertThat(profileService.get(user.getId())).usingRecursiveComparison()
				.ignoringFields("profile").isEqualTo(updated);
		assertThat(positions.count()).isEqualTo(2);
	}

	@Test
	void failedReferenceAndNewCycleUpdatesRestoreExactUserAndPositionRows() {
		JobRole originalRole = role("Engineer");
		JobRole changedRole = role("Architect");
		Team originalTeam = teams.saveAndFlush(Team.create("Original Team", "#123456"));
		Team changedTeam = teams.saveAndFlush(Team.create("Changed Team", "#654321"));
		Position root = position(null, originalTeam.getId(), originalRole);
		Position child = position(root.getId(), null, originalRole);
		User user = users.saveAndFlush(User.create(
				"Original", EmailAddress.of("person@example.com"), root.getId(), "Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN)));
		StateSnapshot before = snapshot(user.getId());

		assertThatThrownBy(() -> profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand(
				"Changed for missing team", child.getId(), UUID.randomUUID(), changedRole.getId(), null)))
				.isInstanceOf(TeamNotFoundException.class);
		assertThat(snapshot(user.getId())).isEqualTo(before);

		assertThatThrownBy(() -> profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand(
				"Changed for cycle", child.getId(), changedTeam.getId(), changedRole.getId(), null)))
				.isInstanceOf(PositionReportingCycleException.class);
		assertThat(snapshot(user.getId())).isEqualTo(before);
	}

	@Test
	void failedFirstCompletionLeavesProvisionedUserAndPositionSetExactlyUnchanged() {
		JobRole role = role("Engineer");
		Position existing = position(null, null, role);
		User provisioned = users.saveAndFlush(User.provision(
				"Provisioned", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));
		StateSnapshot before = snapshot(provisioned.getId());

		assertThatThrownBy(() -> profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), provisioned.getId(), new UserProfileCommand(
				"Attempted completion", existing.getId(), UUID.randomUUID(), role.getId(), "New Supplier")))
				.isInstanceOf(TeamNotFoundException.class);

		assertThat(snapshot(provisioned.getId())).isEqualTo(before);
	}

	@Test
	void effectiveIdenticalProfileUpdateDoesNotAdvanceRevision() {
		JobRole role = role("Engineer");
		Position position = position(null, null, role);
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), position.getId(), "Supplier", Set.of(UserRole.USER));
		user.completeProfile();
		users.saveAndFlush(user);
		long before = revision();

		UserProfileResponse response = profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand(
				"Person", null, null, role.getId(), " Supplier "));

		assertThat(response.positionId()).isEqualTo(position.getId());
		assertThat(revision()).isEqualTo(before);
	}

	private StateSnapshot snapshot(UUID userId) {
		UserRow user = jdbc.queryForObject("""
				SELECT id, full_name, email, position_id, supplier_name, onboarding_state, row_version
				FROM app_user
				WHERE id = ?
				""", (result, row) -> new UserRow(
				(UUID) result.getObject("id"),
				result.getString("full_name"),
				result.getString("email"),
				(UUID) result.getObject("position_id"),
				result.getString("supplier_name"),
				result.getString("onboarding_state"),
				result.getLong("row_version"),
				jdbc.queryForList(
						"SELECT role FROM app_user_role WHERE user_id = ? ORDER BY role", String.class, userId)),
				userId);
		List<PositionRow> positionRows = jdbc.query("""
				SELECT id, manager_position_id, team_id, job_role_id, row_version
				FROM org_position
				ORDER BY id
				""", (result, row) -> new PositionRow(
				(UUID) result.getObject("id"),
				(UUID) result.getObject("manager_position_id"),
				(UUID) result.getObject("team_id"),
				(UUID) result.getObject("job_role_id"),
				result.getLong("row_version")));
		return new StateSnapshot(user, positionRows, revision());
	}

	private record StateSnapshot(UserRow user, List<PositionRow> positions, long revision) {}

	private record UserRow(
			UUID id,
			String fullName,
			String email,
			UUID positionId,
			String supplierName,
			String onboardingState,
			long rowVersion,
			List<String> roles) {}

	private record PositionRow(
			UUID id,
			UUID managerPositionId,
			UUID teamId,
			UUID jobRoleId,
			long rowVersion) {}

	private JobRole role(String name) {
		return jobRoles.saveAndFlush(JobRole.create(name + " " + UUID.randomUUID()));
	}

	private Position position(UUID managerPositionId, UUID teamId, JobRole role) {
		return positions.saveAndFlush(Position.create(managerPositionId, teamId, role));
	}

	private long revision() {
		return jdbc.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private static boolean causeContains(Throwable throwable, String value) {
		for (Throwable current = throwable; current != null; current = current.getCause()) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
		}
		return false;
	}
}

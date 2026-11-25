package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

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

@SpringBootTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, job_role_id = NULL, team_id = NULL, "
				+ "step = 'COMPLETE', organisation_revision = 0 WHERE id = 1",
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
	@Autowired EntityManager entityManager;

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

		userService.assignPosition(user.getId(), former.getId());

		assertThat(revision()).isEqualTo(before);
		userService.assignPosition(user.getId(), destination.getId());
		assertThat(users.findById(user.getId()).orElseThrow().getPositionId()).isEqualTo(destination.getId());
		assertThat(positions.findById(former.getId())).isPresent();
		assertThat(positions.findById(report.getId()).orElseThrow().getManagerPositionId()).isEqualTo(former.getId());

		userService.delete(UUID.randomUUID(), user.getId());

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

		assertThatThrownBy(() -> userService.assignPosition(second.getId(), firstPosition.getId()))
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

		UserProfileResponse completed = profileService.update(user.getId(), new UserProfileCommand(
				"Completed Person", manager.getId(), team.getId(), initialRole.getId(), " Supplier "));

		UUID positionId = completed.positionId();
		assertThat(positionId).isNotNull();
		assertThat(completed.managerPositionId()).isEqualTo(manager.getId());
		assertThat(completed.teamId()).isEqualTo(team.getId());
		assertThat(completed.jobRoleId()).isEqualTo(initialRole.getId());
		assertThat(completed.supplierName()).isEqualTo("Supplier");
		assertThat(positions.count()).isEqualTo(2);
		assertThat(users.findByPositionId(positionId)).map(User::getId).contains(user.getId());

		UserProfileResponse updated = profileService.update(user.getId(), new UserProfileCommand(
				"Updated Person", null, null, replacementRole.getId(), null));

		assertThat(updated.positionId()).isEqualTo(positionId);
		assertThat(updated.managerPositionId()).isNull();
		assertThat(updated.teamId()).isNull();
		assertThat(updated.jobRoleId()).isEqualTo(replacementRole.getId());
		assertThat(profileService.get(user.getId())).isEqualTo(updated);
		assertThat(positions.count()).isEqualTo(2);
	}

	@Test
	void failedReferenceAndCycleUpdatesLeaveUserPositionAndRevisionUnchanged() {
		JobRole role = role("Engineer");
		Position root = position(null, null, role);
		Position child = position(root.getId(), null, role);
		User user = users.saveAndFlush(User.create(
				"Original", EmailAddress.of("person@example.com"), root.getId(), "Supplier", Set.of(UserRole.USER)));
		root.replaceDetails(child.getId(), null, role);
		positions.saveAndFlush(root);
		entityManager.clear();
		long before = revision();

		assertThatThrownBy(() -> profileService.update(user.getId(), new UserProfileCommand(
				"Changed", null, UUID.randomUUID(), role.getId(), null)))
				.isInstanceOf(TeamNotFoundException.class);
		assertUnchanged(user.getId(), root.getId(), "Original", "Supplier", before);

		assertThatThrownBy(() -> profileService.update(user.getId(), new UserProfileCommand(
				"Changed", child.getId(), null, role.getId(), null)))
				.isInstanceOf(PositionReportingCycleException.class);
		assertUnchanged(user.getId(), root.getId(), "Original", "Supplier", before);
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

		UserProfileResponse response = profileService.update(user.getId(), new UserProfileCommand(
				"Person", null, null, role.getId(), " Supplier "));

		assertThat(response.positionId()).isEqualTo(position.getId());
		assertThat(revision()).isEqualTo(before);
	}

	private void assertUnchanged(UUID userId, UUID positionId, String name, String supplier, long revision) {
		entityManager.clear();
		User restored = users.findById(userId).orElseThrow();
		Position restoredPosition = positions.findById(positionId).orElseThrow();
		assertThat(restored.getFullName()).isEqualTo(name);
		assertThat(restored.getSupplierName()).isEqualTo(supplier);
		assertThat(restored.getPositionId()).isEqualTo(positionId);
		assertThat(restoredPosition.getManagerPositionId()).isNotNull();
		assertThat(this.revision()).isEqualTo(revision);
	}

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

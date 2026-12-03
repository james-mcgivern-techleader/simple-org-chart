package com.jm.simpleorgchart.user;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserRevisionComponentTests extends PostgresIntegrationTest {

	@Autowired UserService userService;
	@Autowired UserProfileService profileService;
	@Autowired UserRepository users;
	@Autowired PositionRepository positions;
	@Autowired JobRoleRepository roles;
	@Autowired PlatformTransactionManager transactionManager;
	@Autowired JdbcTemplate jdbc;

	@Test
	void committedCreateAndDeleteEachAdvanceRevisionExactlyOnce() {
		JobRole role = role("Engineer");
		Position position = position(role);
		long before = revision();

		UUID userId = transaction().execute(status -> userService.create(administrator(), command(
				"Created", "created@example.com", position.getId(), Set.of(UserRole.USER))).getId());

		assertThat(revision()).isEqualTo(before + 1);
		Boolean createdExists = transaction().execute(status -> users.existsById(userId));
		assertThat(createdExists).isTrue();

		transaction().executeWithoutResult(status -> userService.delete(administrator(UUID.randomUUID()), userId));

		assertThat(revision()).isEqualTo(before + 2);
		Boolean deletedExists = transaction().execute(status -> users.existsById(userId));
		assertThat(deletedExists).isFalse();
	}

	@Test
	void changedReplaceAndAssignmentAdvanceOnceWhileEffectiveNoOpsDoNotAdvance() {
		JobRole role = role("Engineer");
		Position original = position(role);
		Position destination = position(role);
		User user = users.saveAndFlush(User.create(
				"Original", EmailAddress.of("original@example.com"), original.getId(), Set.of(UserRole.USER)));
		long before = revision();

		transaction().executeWithoutResult(status -> userService.replace(
				administrator(UUID.randomUUID()), user.getId(), command(
						"Changed", "changed@example.com", original.getId(), Set.of(UserRole.USER))));
		assertThat(revision()).isEqualTo(before + 1);

		transaction().executeWithoutResult(status -> userService.replace(
				administrator(UUID.randomUUID()), user.getId(), command(
						"Changed", "changed@example.com", original.getId(), Set.of(UserRole.USER))));
		assertThat(revision()).isEqualTo(before + 1);

		transaction().executeWithoutResult(status -> userService.assignPosition(administrator(), user.getId(), destination.getId()));
		assertThat(revision()).isEqualTo(before + 2);

		transaction().executeWithoutResult(status -> userService.assignPosition(administrator(), user.getId(), destination.getId()));
		assertThat(revision()).isEqualTo(before + 2);
	}

	@Test
	void firstProfileCompletionAdvancesOnceAcrossNestedPositionWriteAndIdenticalUpdateIsANoOp() {
		JobRole role = role("Engineer");
		User provisioned = users.saveAndFlush(User.provision(
				"Provisioned", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));
		long before = revision();

		UserProfileResponse completed = transaction().execute(status -> profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),
				provisioned.getId(), new UserProfileCommand("Completed", null, null, role.getId(), "Supplier")));

		assertThat(completed.positionId()).isNotNull();
		assertThat(revision()).isEqualTo(before + 1);

		transaction().executeWithoutResult(status -> profileService.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),
				provisioned.getId(), new UserProfileCommand("Completed", null, null, role.getId(), " Supplier ")));

		assertThat(revision()).isEqualTo(before + 1);
		assertThat(positions.count()).isEqualTo(1);
	}

	private TransactionTemplate transaction() {
		return new TransactionTemplate(transactionManager);
	}

	private long revision() {
		return transaction().execute(status -> jdbc.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class));
	}

	private JobRole role(String name) {
		return roles.saveAndFlush(JobRole.create(name + " " + UUID.randomUUID()));
	}

	private Position position(JobRole role) {
		return positions.saveAndFlush(Position.create(null, null, role));
	}

	private static UserCommand command(
			String name, String email, UUID positionId, Set<UserRole> roles) {
		return new UserCommand(name, email, positionId, roles);
	}
}

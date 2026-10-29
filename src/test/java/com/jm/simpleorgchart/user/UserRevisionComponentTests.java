package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

@SpringBootTest
@Sql(statements = {
		"UPDATE application_setup SET organisation_revision = 0, step = 'COMPLETE' WHERE id = 1",
		"DELETE FROM app_user"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserRevisionComponentTests extends PostgresIntegrationTest {

	@Autowired
	private UserService userService;

	@Autowired
	private UserProfileService userProfileService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void committedUserCreationAdvancesRevisionOnce() {
		JobRole role = saveRole("Creation Role");
		long revisionBefore = committedRevision();

		UUID createdId = transaction().execute(status -> userService.create(command(
				"Created User", "created@example.com", role, Set.of(UserRole.USER))).getId());
		boolean createdUserExists = transaction().execute(status -> userRepository.existsById(createdId));

		assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
		assertThat(createdUserExists).isTrue();
	}

	@Test
	void committedAdministratorReplacementAdvancesRevisionOnce() {
		JobRole role = saveRole("Administrator Role");
		User administrator = saveUser("Administrator", "administrator@example.com", role,
				Set.of(UserRole.USER, UserRole.ADMIN));
		long revisionBefore = committedRevision();

		transaction().executeWithoutResult(status -> userService.replace(
				administrator.getId(),
				administrator.getId(),
				command("Renamed Administrator", administrator.getEmail().value(), role,
						Set.of(UserRole.USER, UserRole.ADMIN))));
		String committedName = transaction().execute(status -> userRepository.findById(administrator.getId())
				.orElseThrow().getFullName());

		assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
		assertThat(committedName).isEqualTo("Renamed Administrator");
	}

	@Test
	void committedSelfProfileUpdateAdvancesRevisionOnce() {
		JobRole role = saveRole("Profile Role");
		User user = saveUser("Before Profile", "profile@example.com", role, Set.of(UserRole.USER));
		long revisionBefore = committedRevision();

		transaction().executeWithoutResult(status -> userProfileService.update(
				user.getId(), new UserProfileCommand("After Profile", null, null, role.getId())));
		String committedName = transaction().execute(status -> userRepository.findById(user.getId())
				.orElseThrow().getFullName());

		assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
		assertThat(committedName).isEqualTo("After Profile");
	}

	@Test
	void committedUserDeletionAdvancesRevisionOnce() {
		JobRole role = saveRole("Deletion Role");
		User user = saveUser("Delete User", "delete@example.com", role, Set.of(UserRole.USER));
		long revisionBefore = committedRevision();

		transaction().executeWithoutResult(status -> userService.delete(UUID.randomUUID(), user.getId()));
		boolean deletedUserExists = transaction().execute(status -> userRepository.existsById(user.getId()));

		assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
		assertThat(deletedUserExists).isFalse();
	}

	@Test
	void rolledBackDuplicateCreationLeavesRevisionAndUsersUnchanged() {
		JobRole role = saveRole("Rollback Role");
		User existing = saveUser("Existing User", "duplicate@example.com", role, Set.of(UserRole.USER));
		long revisionBefore = committedRevision();
		long userCountBefore = transaction().execute(status -> userRepository.count());

		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> userService.create(command(
				"Duplicate User", existing.getEmail().value(), role, Set.of(UserRole.USER)))))
				.isInstanceOf(DuplicateEmailException.class);
		long committedUserCount = transaction().execute(status -> userRepository.count());
		String committedName = transaction().execute(status -> userRepository.findById(existing.getId())
				.orElseThrow().getFullName());

		assertThat(committedRevision()).isEqualTo(revisionBefore);
		assertThat(committedUserCount).isEqualTo(userCountBefore);
		assertThat(committedName).isEqualTo("Existing User");
	}

	private TransactionTemplate transaction() {
		return new TransactionTemplate(transactionManager);
	}

	private long committedRevision() {
		return transaction().execute(status -> jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class));
	}

	private JobRole saveRole(String name) {
		return jobRoleRepository.saveAndFlush(JobRole.create(name + " " + UUID.randomUUID()));
	}

	private User saveUser(String name, String email, JobRole role, Set<UserRole> roles) {
		return userRepository.saveAndFlush(User.create(
				name, EmailAddress.of(email), null, null, role, roles));
	}

	private static UserCommand command(String name, String email, JobRole role, Set<UserRole> roles) {
		return new UserCommand(name, email, null, null, role.getId(), roles);
	}
}

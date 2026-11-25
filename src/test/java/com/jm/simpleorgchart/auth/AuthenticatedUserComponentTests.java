package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.ApplicationSetup;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.setup.SetupStep;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.EmailAddress;

@SpringBootTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, step = 'UNCLAIMED', job_role_id = NULL, team_id = NULL WHERE id = 1",
		"DELETE FROM app_user"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class AuthenticatedUserComponentTests extends PostgresIntegrationTest {

	@Autowired
	private AuthenticatedUserService authenticatedUserService;

	@MockitoSpyBean
	private UserRepository userRepository;

	@Autowired
	private UserIdentityRepository identityRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private ApplicationSetupRepository applicationSetupRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void newFirstLoginAdvancesRevisionOnceForProvisioningAndInitialAdministratorGrant() {
		long revisionBefore = revision();

		User provisioned = authenticatedUserService.provision(identity("new@example.com"));

		assertThat(provisioned.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(revision()).isEqualTo(revisionBefore + 1);
	}

	@Test
	void changedThenUnchangedLinkedEmailAdvancesOnlyForTheChangedLogin() {
		authenticatedUserService.provision(identity("before@example.com"));
		long revisionBeforeChange = revision();

		authenticatedUserService.provision(identity("after@example.com"));

		assertThat(revision()).isEqualTo(revisionBeforeChange + 1);
		long revisionBeforeNoOp = revision();

		authenticatedUserService.provision(identity(" AFTER@EXAMPLE.COM "));

		assertThat(revision()).isEqualTo(revisionBeforeNoOp);
	}

	@Test
	void linkingMatchingUserAfterSetupCompletionDoesNotAdvanceRevision() {
		jdbcTemplate.update("UPDATE application_setup SET step = 'COMPLETE' WHERE id = 1");
		User existing = userRepository.saveAndFlush(User.provision(
				"Existing User", EmailAddress.of("existing@example.com"), Set.of(UserRole.USER)));
		long revisionBefore = revision();

		User linked = authenticatedUserService.provision(identity("existing@example.com"));

		assertThat(linked.getId()).isEqualTo(existing.getId());
		assertThat(identityRepository.count()).isEqualTo(1);
		assertThat(revision()).isEqualTo(revisionBefore);
	}

	@Test
	void linkedLoginClaimsUnclaimedSetupAndRetainsAdministratorAfterEmailSynchronization() {
		User linked = userRepository.saveAndFlush(User.provision("Local Name", EmailAddress.of("before@example.com"),
				Set.of(UserRole.USER)));
		identityRepository.saveAndFlush(UserIdentity.link(linked, "https://issuer.example.com", "profile-subject"));

		User loggedIn = authenticatedUserService.provision(identity("after@example.com"));

		User persisted = userRepository.findById(linked.getId()).orElseThrow();
		for (User user : List.of(loggedIn, persisted)) {
			assertThat(user.getId()).isEqualTo(linked.getId());
			assertThat(user.getFullName()).isEqualTo("Local Name");
			assertThat(user.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
			assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		}
		ApplicationSetup setup = applicationSetupRepository.findSingleton().orElseThrow();
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
		assertThat(setup.getOwnerUserId()).isEqualTo(linked.getId());
		assertThat(identityRepository.count()).isEqualTo(1);
	}

	@Test
	void emailSynchronizationPreservesProfileEditCommittedByAnOverlappingTransaction() {
		User linked = authenticatedUserService.provision(identity("before@example.com"));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Edited Role"));
		UUID team = teamRepository.saveAndFlush(Team.create("Edited Team", "#123456")).getId();
		Position position = positionRepository.saveAndFlush(Position.create(null, team, jobRole));
		TransactionTemplate loginTransaction = new TransactionTemplate(transactionManager);
		TransactionTemplate profileTransaction = new TransactionTemplate(transactionManager);
		profileTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		User synchronizedUser = loginTransaction.execute(status -> {
			// Force login's persistence context to hold the old profile before the other commit.
			assertThat(userRepository.findById(linked.getId()).orElseThrow().getFullName()).isEqualTo("Original Name");
			profileTransaction.executeWithoutResult(profileStatus -> {
				User edited = userRepository.findById(linked.getId()).orElseThrow();
				edited.assignPosition(position.getId());
				edited.replaceDetails("Edited Name", edited.getEmail(), position.getId(), null,
						Set.of(UserRole.USER, UserRole.ADMIN));
			});
			return authenticatedUserService.provision(identity("after@example.com"));
		});

		User persisted = userRepository.findById(linked.getId()).orElseThrow();
		for (User user : List.of(persisted, synchronizedUser)) {
			assertThat(user.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
			assertThat(user.getFullName()).isEqualTo("Edited Name");
			assertThat(user.getPositionId()).isEqualTo(position.getId());
			assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		}
	}

	@Test
	void synchronizedEmailCollisionRollsBackWithoutChangingEitherUser() {
		User linked = authenticatedUserService.provision(identity("before@example.com"));
		User owner = userRepository.saveAndFlush(User.provision("Other User", EmailAddress.of("owned@example.com"),
				Set.of(UserRole.USER)));
		assertThatThrownBy(() -> authenticatedUserService.provision(identity("owned@example.com")))
				.isInstanceOf(IdentityLinkConflictException.class);
		assertThat(userRepository.findById(linked.getId()).orElseThrow().getEmail()).isEqualTo(EmailAddress.of("before@example.com"));
		assertThat(userRepository.findById(owner.getId()).orElseThrow().getEmail()).isEqualTo(EmailAddress.of("owned@example.com"));
		assertThat(identityRepository.count()).isEqualTo(1);
	}

	@Test
	void databaseRejectsAnEmailCollisionCommittedAfterThePreflightCheck() {
		User linked = authenticatedUserService.provision(identity("before@example.com"));
		EmailAddress contestedEmail = EmailAddress.of("contested@example.com");
		TransactionTemplate competingTransaction = new TransactionTemplate(transactionManager);
		competingTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		org.mockito.Mockito.doAnswer(invocation -> {
			boolean alreadyOwned = userRepository.existsByEmail(contestedEmail);
			assertThat(alreadyOwned).isFalse();
			competingTransaction.executeWithoutResult(status -> userRepository.saveAndFlush(User.provision(
					"Competing Owner", contestedEmail, Set.of(UserRole.USER))));
			return alreadyOwned;
		}).when(userRepository).existsByEmailAndIdNot(contestedEmail, linked.getId());

		assertThatThrownBy(() -> authenticatedUserService.provision(identity("contested@example.com")))
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

		assertThat(userRepository.findById(linked.getId()).orElseThrow().getEmail()).isEqualTo(EmailAddress.of("before@example.com"));
		assertThat(userRepository.findByEmail(contestedEmail).orElseThrow().getFullName()).isEqualTo("Competing Owner");
		assertThat(userRepository.count()).isEqualTo(2);
		assertThat(identityRepository.count()).isEqualTo(1);
	}

	private static OidcIdentity identity(String email) {
		return new OidcIdentity("https://issuer.example.com", "profile-subject", email, true, "Original Name", null, null);
	}

	@Test
	void concurrentFirstLoginsLeaveExactlyOneUserAndOneIdentity() throws Exception {
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Future<?>> attempts = new ArrayList<>();
			for (int attempt = 0; attempt < 2; attempt++) {
				attempts.add(executor.submit(provisionAfter(start)));
			}
			for (Future<?> attempt : attempts) {
				awaitAttempt(attempt);
			}
		}
		finally {
			executor.shutdown();
			assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(userRepository.count()).isEqualTo(1);
		assertThat(identityRepository.count()).isEqualTo(1);
		assertThat(identityRepository.findByIssuerAndSubject("https://issuer.example.com", "concurrent-subject")).isPresent();
	}

	@Test
	void concurrentDistinctFirstLoginsChooseExactlyOneSetupAdministrator() throws Exception {
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<User> first = executor.submit(provisionAfter(
					start, "first-subject", "first@example.com", "First User"));
			Future<User> second = executor.submit(provisionAfter(
					start, "second-subject", "second@example.com", "Second User"));

			assertThat(first.get(15, TimeUnit.SECONDS)).isNotNull();
			assertThat(second.get(15, TimeUnit.SECONDS)).isNotNull();
		}
		finally {
			executor.shutdown();
			assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
		}

		List<User> users = userRepository.findAll();
		assertThat(users).hasSize(2);
		assertThat(identityRepository.count()).isEqualTo(2);
		assertThat(users).filteredOn(user -> user.hasRole(UserRole.ADMIN)).hasSize(1);
		ApplicationSetup setup = applicationSetupRepository.findSingleton().orElseThrow();
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
		assertThat(users).filteredOn(user -> user.hasRole(UserRole.ADMIN))
				.extracting(User::getId)
				.containsExactly(setup.getOwnerUserId());
	}

	private Callable<?> provisionAfter(CyclicBarrier start) {
		return () -> {
			start.await(10, TimeUnit.SECONDS);
			return authenticatedUserService.provision(new OidcIdentity(
					"https://issuer.example.com", "concurrent-subject", "concurrent@example.com", true,
					"Concurrent User", "Concurrent", "User"));
		};
	}

	private Callable<User> provisionAfter(CyclicBarrier start, String subject, String email, String name) {
		return () -> {
			start.await(10, TimeUnit.SECONDS);
			return authenticatedUserService.provision(new OidcIdentity(
					"https://issuer.example.com", subject, email, true, name, null, null));
		};
	}

	private static void awaitAttempt(Future<?> attempt) throws Exception {
		try {
			attempt.get(15, TimeUnit.SECONDS);
		}
		catch (ExecutionException expectedLosingAttempt) {
			assertThat(expectedLosingAttempt.getCause()).isNotNull();
		}
	}

	private long revision() {
		return applicationSetupRepository.findSingleton().orElseThrow().getOrganisationRevision();
	}
}

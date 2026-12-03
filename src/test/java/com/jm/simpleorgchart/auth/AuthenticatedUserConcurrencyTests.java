package com.jm.simpleorgchart.auth;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.setup.SetupStep;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class AuthenticatedUserConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired
	private AuthenticatedUserService authenticatedUserService;

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;
	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private UserIdentityRepository identityRepository;

	@Autowired
	private ApplicationSetupRepository setupRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@ParameterizedTest
	@ValueSource(strings = { "linked@example.com", "changed@example.com" })
	void repeatLoginAndScalarEditCommitWithoutDeadlock(String loginEmail) throws Exception {
		User actor = saveAdministrator();
		User linked = saveLinkedUser();
		long revisionBefore = committedRevision();

		User loggedIn = raceWithRepeatLogin(() -> userService.replace(administrator(actor.getId()), linked.getId(),
				new UserCommand(
						"Edited Name", "linked@example.com", linked.getPositionId(), Set.of(UserRole.USER))),
				loginEmail);

		User persisted = userRepository.findById(linked.getId()).orElseThrow();
		for (User user : java.util.List.of(loggedIn, persisted)) {
			assertThat(user.getId()).isEqualTo(linked.getId());
			assertThat(user.getFullName()).isEqualTo("Edited Name");
			assertThat(user.getEmail()).isEqualTo(EmailAddress.of(loginEmail));
			assertThat(user.getRoles()).containsExactly(UserRole.USER);
		}
		assertThat(identityRepository.count()).isEqualTo(1);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.COMPLETE);
		assertThat(committedRevision()).isEqualTo(revisionBefore
				+ (loginEmail.equals("changed@example.com") ? 2 : 1));
	}

	@Test
	void deletionAndRepeatLoginReprovisionWithoutDeadlock() throws Exception {
		User actor = saveAdministrator();
		User linked = saveLinkedUser();
		long revisionBefore = committedRevision();

		User loggedIn = raceWithRepeatLogin(
				() -> userService.delete(administrator(actor.getId()), linked.getId()), "linked@example.com");

		assertThat(userRepository.findById(linked.getId())).isEmpty();
		assertThat(loggedIn.getId()).isNotEqualTo(linked.getId());
		assertThat(identityRepository.count()).isEqualTo(1);
		assertThat(userRepository.findAll()).extracting(User::getId)
				.containsExactlyInAnyOrder(actor.getId(), loggedIn.getId());
		assertThat(userRepository.findById(actor.getId()).orElseThrow().getRoles()).contains(UserRole.ADMIN);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.COMPLETE);
		assertThat(committedRevision()).isEqualTo(revisionBefore + 2);
	}

	private User raceWithRepeatLogin(Runnable mutation, String loginEmail) throws Exception {
		CountDownLatch setupLocked = new CountDownLatch(1);
		CountDownLatch applyMutation = new CountDownLatch(1);
		CountDownLatch loginStarted = new CountDownLatch(1);
		AtomicInteger mutationPid = new AtomicInteger();
		AtomicInteger loginPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<?> mutationTransaction = executor.submit(() ->
					new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
						mutationPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
						// Pause at the same setup-before-user boundary used by replace and delete.
						setupRepository.findSingletonForUpdate().orElseThrow();
						setupLocked.countDown();
						await(applyMutation, "apply the user mutation");
						mutation.run();
						userRepository.flush();
					}));
			assertThat(setupLocked.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<User> loginTransaction = executor.submit(() ->
					new TransactionTemplate(transactionManager).execute(status -> {
						loginPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
						loginStarted.countDown();
						return authenticatedUserService.provision(new OidcIdentity(
								"https://issuer.example.com", "linked-subject", loginEmail, true,
								"Provider Name", null, null));
					}));
			assertThat(loginStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			awaitSetupLockWait(loginPid.get(), mutationPid.get());
			assertThat(loginTransaction).isNotDone();

			// If login already holds the user row, releasing this latch creates the lock-order cycle.
			applyMutation.countDown();
			mutationTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			return loginTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
		}
		finally {
			applyMutation.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private void awaitSetupLockWait(int waitingPid, int blockingPid) {
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		do {
			Boolean waiting = jdbcTemplate.queryForObject("""
					SELECT EXISTS (
					  SELECT 1 FROM pg_stat_activity activity
					  JOIN pg_locks lock ON lock.pid = activity.pid
					  WHERE activity.pid = ?
					    AND activity.wait_event_type = 'Lock'
					    AND activity.query LIKE '%application_setup%'
					    AND NOT lock.granted
					    AND ? = ANY(pg_blocking_pids(activity.pid))
					)
					""", Boolean.class, waitingPid, blockingPid);
			if (Boolean.TRUE.equals(waiting)) {
				return;
			}
		}
		while (System.nanoTime() < deadline);
		throw new AssertionError("Repeat login did not wait on the user mutation's setup-row lock");
	}

	private User saveAdministrator() {
		return userRepository.saveAndFlush(User.provision("Administrator", EmailAddress.of("admin@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	private User saveLinkedUser() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Linked Role " + java.util.UUID.randomUUID()));
		Position position = positionRepository.saveAndFlush(Position.create(null, null, role));
		User user = userRepository.saveAndFlush(User.create("Original Name", EmailAddress.of("linked@example.com"),
				position.getId(), Set.of(UserRole.USER)));
		identityRepository.saveAndFlush(UserIdentity.link(user, "https://issuer.example.com", "linked-subject"));
		return user;
	}

	private long committedRevision() {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private static void await(CountDownLatch latch, String description) {
		try {
			if (!latch.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new IllegalStateException("Timed out waiting to " + description);
			}
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting to " + description, exception);
		}
	}
}

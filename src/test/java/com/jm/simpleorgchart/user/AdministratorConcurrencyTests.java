package com.jm.simpleorgchart.user;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
class AdministratorConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;
	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void concurrentDemotionsCommitOnlyOne() throws Exception {
		User first = saveAdministrator("First", "first@example.com");
		User second = saveAdministrator("Second", "second@example.com");

		assertOnlyFirstTransactionCommits(
				() -> userService.replace(administrator(first.getId()), second.getId(), demotion(second)),
				() -> userService.replace(administrator(second.getId()), first.getId(), demotion(first)));

		assertThat(userRepository.findById(first.getId()).orElseThrow().getRoles())
				.containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(userRepository.findById(second.getId()).orElseThrow().getRoles())
				.containsExactly(UserRole.USER);
	}

	@Test
	void concurrentDemotionAndDeletionCommitOnlyOne() throws Exception {
		User first = saveAdministrator("First", "first@example.com");
		User second = saveAdministrator("Second", "second@example.com");

		assertOnlyFirstTransactionCommits(
				() -> userService.replace(administrator(first.getId()), second.getId(), demotion(second)),
				() -> userService.delete(administrator(second.getId()), first.getId()));

		assertThat(userRepository.count()).isEqualTo(2);
		assertThat(userRepository.findById(first.getId()).orElseThrow().getRoles())
				.containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(userRepository.findById(second.getId()).orElseThrow().getRoles())
				.containsExactly(UserRole.USER);
	}

	private void assertOnlyFirstTransactionCommits(Runnable firstChange, Runnable secondChange) throws Exception {
		long revisionBefore = committedRevision();
		CountDownLatch firstChangeReturned = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		CountDownLatch secondTransactionStarted = new CountDownLatch(1);
		AtomicInteger firstBackendPid = new AtomicInteger();
		AtomicInteger secondBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> firstTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					firstBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					firstChange.run();
					userRepository.flush();
					firstChangeReturned.countDown();
					await(releaseFirstTransaction, "release the first transaction");
				});
				return null;
			});
			assertThat(firstChangeReturned.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<Void> secondTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					secondBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					secondTransactionStarted.countDown();
					secondChange.run();
				});
				return null;
			});
			assertThat(secondTransactionStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			awaitSetupLockWait(secondBackendPid.get(), firstBackendPid.get());
			assertThat(secondTransaction).isNotDone();
			// A separate connection sees both administrators until the first transaction commits.
			assertThat(committedAdministratorCount()).isEqualTo(2);

			releaseFirstTransaction.countDown();
			firstTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			assertThat(committedAdministratorCount()).isEqualTo(1);
			assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
			assertThatThrownBy(() -> secondTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(AdministratorRequiredException.class);
			assertThat(committedAdministratorCount()).isEqualTo(1);
			assertThat(committedRevision()).isEqualTo(revisionBefore + 1);
		}
		finally {
			releaseFirstTransaction.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private void awaitSetupLockWait(int waitingBackendPid, int blockingBackendPid) {
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		do {
			Boolean waiting = jdbcTemplate.queryForObject("""
					SELECT EXISTS (
					  SELECT 1
					  FROM pg_stat_activity activity
					  JOIN pg_locks lock ON lock.pid = activity.pid
					  WHERE activity.pid = ?
					    AND activity.wait_event_type = 'Lock'
					    AND activity.query LIKE '%application_setup%'
					    AND NOT lock.granted
					    AND ? = ANY(pg_blocking_pids(activity.pid))
					)
					""", Boolean.class, waitingBackendPid, blockingBackendPid);
			if (Boolean.TRUE.equals(waiting)) {
				return;
			}
		}
		while (System.nanoTime() < deadline);
		throw new AssertionError("Transaction two did not wait on the first transaction's setup-row lock");
	}

	private long committedAdministratorCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_user_role WHERE role = 'ADMIN'", Long.class);
	}

	private long committedRevision() {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private User saveAdministrator(String name, String email) {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Role " + email + " " + java.util.UUID.randomUUID()));
		Position position = positionRepository.saveAndFlush(Position.create(null, null, role));
		return userRepository.saveAndFlush(User.create(
				name, EmailAddress.of(email), position.getId(), Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	private static UserCommand demotion(User user) {
		return new UserCommand(
				user.getFullName(), user.getEmail().value(), user.getPositionId(), Set.of(UserRole.USER));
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

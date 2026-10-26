package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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

@SpringBootTest
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ReportingLineConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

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

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void concurrentInverseAssignmentsCommitOnlyOneReportingLine(boolean throughProfile) throws Exception {
		User first = saveRoot("First", "first@example.com");
		User second = saveRoot("Second", "second@example.com");
		CountDownLatch firstReplaceReturned = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		CountDownLatch secondTransactionStarted = new CountDownLatch(1);
		AtomicInteger firstBackendPid = new AtomicInteger();
		AtomicInteger secondBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> firstTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					firstBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					userService.replace(UUID.randomUUID(), first.getId(), command(first, second.getId()));
					firstReplaceReturned.countDown();
					await(releaseFirstTransaction, "release the first transaction");
				});
				return null;
			});
			assertThat(firstReplaceReturned.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<Void> secondTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					secondBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					secondTransactionStarted.countDown();
					if (throughProfile) {
						userProfileService.update(second.getId(),
								new UserProfileCommand(second.getFullName(), first.getId(), null,
										second.getJobRole().getId()));
					}
					else {
						userService.replace(UUID.randomUUID(), second.getId(), command(second, first.getId()));
					}
				});
				return null;
			});
			assertThat(secondTransactionStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			// Profile updates do not take the setup lock, so they independently test the advisory lock.
			awaitWriteLockWait(secondBackendPid.get(), firstBackendPid.get(), throughProfile);
			assertThat(secondTransaction).isNotDone();

			releaseFirstTransaction.countDown();
			firstTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			assertThatThrownBy(() -> secondTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(ReportingCycleException.class);

			User persistedFirst = userRepository.findById(first.getId()).orElseThrow();
			User persistedSecond = userRepository.findById(second.getId()).orElseThrow();
			assertThat(persistedFirst.getManagerId()).isEqualTo(second.getId());
			assertThat(persistedSecond.getManagerId()).isNull();
		}
		finally {
			releaseFirstTransaction.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private void awaitWriteLockWait(int backendPid, int blockingBackendPid, boolean throughProfile) {
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		do {
			Boolean waiting = jdbcTemplate.queryForObject("""
					SELECT EXISTS (
					  SELECT 1
					  FROM pg_locks lock
					  JOIN pg_stat_activity activity ON activity.pid = lock.pid
					  WHERE lock.pid = ?
					    AND NOT lock.granted
					    AND ? = ANY(pg_blocking_pids(activity.pid))
					    AND CASE WHEN ? THEN lock.locktype = 'advisory'
					        ELSE activity.query LIKE '%application_setup%' END
					)
					""", Boolean.class, backendPid, blockingBackendPid, throughProfile);
			if (Boolean.TRUE.equals(waiting)) {
				return;
			}
		}
		while (System.nanoTime() < deadline);
		throw new AssertionError("Transaction two did not wait on the first transaction's "
				+ (throughProfile ? "reporting advisory lock" : "setup-row lock"));
	}

	private User saveRoot(String name, String email) {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Role " + email + " " + UUID.randomUUID()));
		return userRepository.saveAndFlush(User.create(
				name, EmailAddress.of(email), null, null, role, Set.of(UserRole.USER)));
	}

	private static UserCommand command(User user, java.util.UUID managerId) {
		return new UserCommand(
				user.getFullName(),
				user.getEmail().value(),
				managerId,
				null,
				user.getJobRole().getId(),
				Set.of(UserRole.USER));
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

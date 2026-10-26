package com.jm.simpleorgchart.user;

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

@SpringBootTest
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ReportingLineConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void concurrentInverseAssignmentsCommitOnlyOneReportingLine() throws Exception {
		User first = saveRoot("First", "first@example.com");
		User second = saveRoot("Second", "second@example.com");
		CountDownLatch firstReplaceReturned = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		CountDownLatch secondTransactionStarted = new CountDownLatch(1);
		AtomicInteger secondBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> firstTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					userService.replace(first.getId(), command(first, second.getId()));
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
					userService.replace(second.getId(), command(second, first.getId()));
				});
				return null;
			});
			assertThat(secondTransactionStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			awaitReportingLockWait(secondBackendPid.get());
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

	private void awaitReportingLockWait(int backendPid) {
		long lockKey = ReportingLineWriteLock.REPORTING_LINE_LOCK_KEY;
		long classId = lockKey >>> 32;
		long objectId = lockKey & 0xffffffffL;
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		do {
			Boolean waiting = jdbcTemplate.queryForObject("""
					SELECT EXISTS (
					  SELECT 1
					  FROM pg_locks
					  WHERE pid = ?
					    AND locktype = 'advisory'
					    AND classid::bigint = ?
					    AND objid::bigint = ?
					    AND objsubid = 1
					    AND NOT granted
					)
					""", Boolean.class, backendPid, classId, objectId);
			if (Boolean.TRUE.equals(waiting)) {
				return;
			}
		}
		while (System.nanoTime() < deadline);
		throw new AssertionError("Transaction two did not wait on the reporting advisory lock");
	}

	private User saveRoot(String name, String email) {
		return userRepository.saveAndFlush(User.create(
				name, EmailAddress.of(email), null, null, null, Set.of(UserRole.USER)));
	}

	private static UserCommand command(User user, java.util.UUID managerId) {
		return new UserCommand(
				user.getFullName(),
				user.getEmail().value(),
				managerId,
				null,
				null,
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

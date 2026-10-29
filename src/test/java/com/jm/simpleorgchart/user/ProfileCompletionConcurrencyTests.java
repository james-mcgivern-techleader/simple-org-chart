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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;

@SpringBootTest
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProfileCompletionConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired
	private UserProfileService profileService;

	@Autowired
	private UserRepository userRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void concurrentProfileSavesSerializeAndPreserveCompletedState() throws Exception {
		User user = saveUser();
		CountDownLatch firstUpdated = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		CountDownLatch secondTransactionStarted = new CountDownLatch(1);
		AtomicInteger firstBackendPid = new AtomicInteger();
		AtomicInteger secondBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> first = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					firstBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					profileService.update(user.getId(), unchanged(user));
					firstUpdated.countDown();
					await(releaseFirstTransaction, "release the first profile save");
				});
				return null;
			});
			assertThat(firstUpdated.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<Void> second = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					secondBackendPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					secondTransactionStarted.countDown();
					profileService.update(user.getId(), unchanged(user));
				});
				return null;
			});
			assertThat(secondTransactionStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			awaitSetupLockWait(secondBackendPid.get(), firstBackendPid.get());
			assertThat(second).isNotDone();

			releaseFirstTransaction.countDown();
			first.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			second.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);

			assertThat(userRepository.findById(user.getId()).orElseThrow().getOnboardingState())
					.isEqualTo(UserOnboardingState.COMPLETE);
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
		throw new AssertionError("Second profile save did not wait on the first transaction's setup-row lock");
	}

	@Test
	void staleAdministratorEditCannotClearAConcurrentProfileCompletion() throws Exception {
		User user = saveUser();
		CountDownLatch administratorLoaded = new CountDownLatch(1);
		CountDownLatch commitAdministrator = new CountDownLatch(1);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<Void> administrator = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					User stale = userRepository.findById(user.getId()).orElseThrow();
					stale.replaceDetails(
							"Administrator edit", stale.getEmail(), null, null, stale.getJobRole(), Set.of(UserRole.USER));
					administratorLoaded.countDown();
					await(commitAdministrator, "commit the administrator edit");
				});
				return null;
			});
			assertThat(administratorLoaded.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			new TransactionTemplate(transactionManager).executeWithoutResult(status ->
					profileService.update(user.getId(), unchanged(user)));
			UserOnboardingState completion = userRepository.findById(user.getId()).orElseThrow().getOnboardingState();
			assertThat(completion).isEqualTo(UserOnboardingState.COMPLETE);

			commitAdministrator.countDown();
			assertThatThrownBy(() -> administrator.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasCauseInstanceOf(ObjectOptimisticLockingFailureException.class);
			assertThat(userRepository.findById(user.getId()).orElseThrow().getOnboardingState())
					.isEqualTo(completion);
		}
		finally {
			commitAdministrator.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private User saveUser() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer " + java.util.UUID.randomUUID()));
		return userRepository.saveAndFlush(User.create(
				"Person", EmailAddress.of("person@example.com"), null, null, role, Set.of(UserRole.USER)));
	}

	private static UserProfileCommand unchanged(User user) {
		return new UserProfileCommand(user.getFullName(), null, null, user.getJobRole().getId(), null);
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

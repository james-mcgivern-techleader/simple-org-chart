package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;

@SpringBootTest
@ConfiguredApplicationTest
@Sql(statements = "UPDATE application_setup SET organisation_revision = 0 WHERE id = 1",
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationWriteGuardTests extends PostgresIntegrationTest {
	private static final com.jm.simpleorgchart.history.OrganisationChangeContext CONTEXT = new com.jm.simpleorgchart.history.OrganisationChangeContext(new com.jm.simpleorgchart.history.OrganisationChangeActor(UUID.randomUUID(),"Guard test"),com.jm.simpleorgchart.history.OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);
	private static TeamHistoryEvent.Created event(){return new TeamHistoryEvent.Created(new OrganisationHistoryState.Team(UUID.randomUUID(),"Team","#123456"),Map.of());}

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired
	private OrganisationWriteGuard guard;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void lockWithoutMarkDoesNotAdvanceRevision() {
		transaction().executeWithoutResult(status -> guard.lock());

		assertThat(committedRevision()).isZero();
	}

	@Test
	void semanticRecordingRequiresAnExplicitContextAndCaughtFailureStillRollsBack() {
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			var write = guard.lock();
			assertThatThrownBy(() -> write.record(new TeamHistoryEvent.Created(
					new OrganisationHistoryState.Team(UUID.randomUUID(), "Team", "#123456"), Map.of())))
					.isInstanceOf(IllegalStateException.class);
		})).isInstanceOf(RuntimeException.class);
		assertThat(committedRevision()).isZero();
	}

	@Test
	void currentRevisionReflectsTheLockedSetupWhileTheTransactionIsActive() {
		transaction().executeWithoutResult(status -> {
			OrganisationWrite write = guard.lock(CONTEXT);
			assertThat(write.currentRevision()).isZero();

			write.record(event());

			assertThat(write.currentRevision()).isEqualTo(1);
		});

		assertThat(committedRevision()).isEqualTo(1);
	}

	@Test
	void currentRevisionAfterTransactionCompletionIsRejected() {
		AtomicReference<OrganisationWrite> write = new AtomicReference<>();
		transaction().executeWithoutResult(status -> write.set(guard.lock()));

		assertThatThrownBy(() -> write.get().currentRevision())
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Organisation write is no longer bound to the current transaction");
	}

	@Test
	void repeatedMarksAndNestedLocksAdvanceOnceInOneTransaction() {
		transaction().executeWithoutResult(status -> {
			OrganisationWrite first = guard.lock(CONTEXT);
			first.record(event());
			first.record(event());
			guard.lock(CONTEXT).record(event());
		});

		assertThat(committedRevision()).isEqualTo(1);
	}

	@Test
	void flushClearAndNestedLockStillAdvanceOnlyOnce() {
		transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(event());
			entityManager.flush();
			entityManager.clear();
			guard.lock(CONTEXT).record(event());
		});

		assertThat(committedRevision()).isEqualTo(1);
	}

	@Test
	void separateTransactionsAdvanceSeparately() {
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(event()));
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(event()));

		assertThat(committedRevision()).isEqualTo(2);
	}

	@Test
	void rollbackAfterMarkLeavesCommittedRevisionUnchanged() {
		transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(event());
			status.setRollbackOnly();
		});

		assertThat(committedRevision()).isZero();
	}

	@Test
	void recordingAfterTransactionCompletionIsRejected() {
		AtomicReference<OrganisationWrite> write = new AtomicReference<>();
		transaction().executeWithoutResult(status -> write.set(guard.lock()));

		assertThatThrownBy(() -> write.get().record(event()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(committedRevision()).isZero();
	}

	@Test
	void lockRequiresAnExistingTransaction() {
		assertThatThrownBy(guard::lock)
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void concurrentTransactionsSerializeOnTheSingletonRow() throws Exception {
		CountDownLatch firstLocked = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		CountDownLatch secondTransactionStarted = new CountDownLatch(1);
		AtomicInteger firstBackendPid = new AtomicInteger();
		AtomicInteger secondBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> firstTransaction = executor.submit(() -> {
				transaction().executeWithoutResult(status -> {
					firstBackendPid.set(backendPid());
					guard.lock(CONTEXT).record(event());
					firstLocked.countDown();
					await(releaseFirstTransaction, "release the first transaction");
				});
				return null;
			});
			assertThat(firstLocked.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<Void> secondTransaction = executor.submit(() -> {
				transaction().executeWithoutResult(status -> {
					secondBackendPid.set(backendPid());
					secondTransactionStarted.countDown();
					guard.lock(CONTEXT).record(event());
				});
				return null;
			});
			assertThat(secondTransactionStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			awaitSetupLockWait(secondBackendPid.get(), firstBackendPid.get());
			assertThat(secondTransaction).isNotDone();

			releaseFirstTransaction.countDown();
			firstTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			secondTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);

			assertThat(committedRevision()).isEqualTo(2);
		}
		finally {
			releaseFirstTransaction.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private TransactionTemplate transaction() {
		return new TransactionTemplate(transactionManager);
	}

	private long committedRevision() {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private int backendPid() {
		return jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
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

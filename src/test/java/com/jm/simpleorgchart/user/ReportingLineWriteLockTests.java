package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;

@SpringBootTest
class ReportingLineWriteLockTests extends PostgresIntegrationTest {

	private static final Duration FUTURE_TIMEOUT = Duration.ofSeconds(10);
	private static final long EXPECTED_REPORTING_LINE_LOCK_KEY = 0x534F435F5250544CL;

	@Autowired
	private ReportingLineWriteLock writeLock;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void acquireRequiresAnExistingTransaction() {
		assertThatThrownBy(writeLock::acquire)
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void acquireUsesATransactionLevelPostgresLock() throws Exception {
		CountDownLatch firstTransactionHasLock = new CountDownLatch(1);
		CountDownLatch releaseFirstTransaction = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> firstTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					writeLock.acquire();
					firstTransactionHasLock.countDown();
					await(releaseFirstTransaction);
				});
				return null;
			});
			assertThat(firstTransactionHasLock.await(FUTURE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<Boolean> competingTransaction = executor.submit(() ->
					new TransactionTemplate(transactionManager).execute(status ->
							jdbcTemplate.queryForObject(
									"SELECT pg_try_advisory_xact_lock(?)",
									Boolean.class,
									EXPECTED_REPORTING_LINE_LOCK_KEY)));

			assertThat(competingTransaction.get(FUTURE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isFalse();
			releaseFirstTransaction.countDown();
			firstTransaction.get(FUTURE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);

			Boolean acquiredAfterCommit = new TransactionTemplate(transactionManager).execute(status ->
					jdbcTemplate.queryForObject(
							"SELECT pg_try_advisory_xact_lock(?)",
							Boolean.class,
							EXPECTED_REPORTING_LINE_LOCK_KEY));
			assertThat(acquiredAfterCommit).isTrue();
		}
		finally {
			releaseFirstTransaction.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(FUTURE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(FUTURE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new IllegalStateException("Timed out waiting to release the first transaction");
			}
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting to release the first transaction", exception);
		}
	}
}

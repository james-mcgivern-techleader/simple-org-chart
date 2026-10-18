package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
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
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.UserRepository;

@SpringBootTest
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class AuthenticatedUserComponentTests extends PostgresIntegrationTest {

	@Autowired
	private AuthenticatedUserService authenticatedUserService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private UserIdentityRepository identityRepository;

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

	private Callable<?> provisionAfter(CyclicBarrier start) {
		return () -> {
			start.await(10, TimeUnit.SECONDS);
			return authenticatedUserService.provision(new OidcIdentity(
					"https://issuer.example.com", "concurrent-subject", "concurrent@example.com", true,
					"Concurrent User", "Concurrent", "User"));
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
}

package com.jm.simpleorgchart.position;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, job_role_id = NULL, team_id = NULL, "
				+ "step = 'COMPLETE', organisation_revision = 0 WHERE id = 1",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class PositionOccupancyConcurrencyTests extends PostgresIntegrationTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;
	@Autowired JdbcTemplate jdbc;
	@Autowired PlatformTransactionManager transactionManager;
	@Autowired PositionRepository positions;
	@Autowired UserRepository users;
	@Autowired JobRoleRepository roles;

	private JobRole role;
	private User administrator;

	@BeforeEach
	void createAdministrator() {
		role = roles.saveAndFlush(JobRole.create("Concurrency Role " + UUID.randomUUID()));
		administrator = user("Administrator", "administrator@example.com", position(),
				Set.of(UserRole.USER, UserRole.ADMIN));
	}

	@Test
	void concurrentPublicFillsYieldOneSuccessAndOneOccupiedConflictWithoutLosingEitherPriorPosition()
			throws Exception {
		Position target = position();
		Position firstPrior = position();
		Position secondPrior = position();
		User first = user("First", "first@example.com", firstPrior, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", secondPrior, Set.of(UserRole.USER));
		long before = revision();
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<MvcResult> firstFill = executor.submit(() -> {
				await(start, "start the first fill");
				return assign(target.getId(), first.getId());
			});
			Future<MvcResult> secondFill = executor.submit(() -> {
				await(start, "start the second fill");
				return assign(target.getId(), second.getId());
			});
			start.countDown();

			List<MvcResult> results = List.of(
					firstFill.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS),
					secondFill.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
			assertThat(results).extracting(result -> result.getResponse().getStatus())
					.containsExactlyInAnyOrder(200, 409);
			MvcResult conflict = results.stream()
					.filter(result -> result.getResponse().getStatus() == 409)
					.findFirst().orElseThrow();
			assertThat(jsonMapper.readTree(conflict.getResponse().getContentAsString()).get("code").stringValue())
					.isEqualTo("POSITION_OCCUPIED");

			User winner = users.findByPositionId(target.getId()).orElseThrow();
			User loser = winner.getId().equals(first.getId()) ? second : first;
			UUID loserPrior = loser.getId().equals(first.getId()) ? firstPrior.getId() : secondPrior.getId();
			assertThat(users.findById(loser.getId()).orElseThrow().getPositionId()).isEqualTo(loserPrior);
			assertThat(positions.findAllById(Set.of(firstPrior.getId(), secondPrior.getId(), target.getId())))
					.hasSize(3);
			assertThat(revision()).isEqualTo(before + 1);
		}
		finally {
			start.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	@Test
	void databaseConstraintRaceIsTranslatedToOccupiedAndRollsBackTheApplicationLoser() throws Exception {
		Position target = position();
		Position winnerPrior = position();
		Position loserPrior = position();
		User winner = user("Database winner", "winner@example.com", winnerPrior, Set.of(UserRole.USER));
		User loser = user("Application loser", "loser@example.com", loserPrior, Set.of(UserRole.USER));
		CountDownLatch winnerUpdated = new CountDownLatch(1);
		CountDownLatch releaseWinner = new CountDownLatch(1);
		AtomicInteger winnerBackendPid = new AtomicInteger();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Void> winnerTransaction = executor.submit(() -> {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					winnerBackendPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
					jdbc.update("UPDATE app_user SET position_id = ? WHERE id = ?", target.getId(), winner.getId());
					winnerUpdated.countDown();
					await(releaseWinner, "commit the database winner");
				});
				return null;
			});
			assertThat(winnerUpdated.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			Future<MvcResult> loserRequest = executor.submit(() -> assign(target.getId(), loser.getId()));
			awaitUniqueConstraintWait(winnerBackendPid.get());
			assertThat(loserRequest).isNotDone();

			releaseWinner.countDown();
			winnerTransaction.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			MvcResult rejected = loserRequest.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			assertThat(rejected.getResponse().getStatus()).isEqualTo(409);
			assertThat(jsonMapper.readTree(rejected.getResponse().getContentAsString()).get("code").stringValue())
					.isEqualTo("POSITION_OCCUPIED");

			assertThat(users.findById(winner.getId()).orElseThrow().getPositionId()).isEqualTo(target.getId());
			assertThat(users.findById(loser.getId()).orElseThrow().getPositionId()).isEqualTo(loserPrior.getId());
			assertThat(positions.findAllById(Set.of(winnerPrior.getId(), loserPrior.getId(), target.getId())))
					.hasSize(3);
		}
		finally {
			releaseWinner.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	private MvcResult assign(UUID positionId, UUID userId) throws Exception {
		return mockMvc.perform(put("/api/positions/{id}/occupant", positionId)
				.with(oidcLogin().oidcUser(principal(administrator)))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"userId\":\"" + userId + "\"}"))
				.andReturn();
	}

	private void awaitUniqueConstraintWait(int blockingBackendPid) {
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		do {
			Boolean waiting = jdbc.queryForObject("""
					SELECT EXISTS (
					  SELECT 1
					  FROM pg_stat_activity activity
					  WHERE activity.wait_event_type = 'Lock'
					    AND activity.query LIKE 'update app_user%'
					    AND ? = ANY(pg_blocking_pids(activity.pid))
					)
					""", Boolean.class, blockingBackendPid);
			if (Boolean.TRUE.equals(waiting)) {
				return;
			}
		}
		while (System.nanoTime() < deadline);
		throw new AssertionError("Application assignment did not wait on the unique position constraint");
	}

	private Position position() {
		return positions.saveAndFlush(Position.create(null, null, role));
	}

	private User user(String name, String email, Position position, Set<UserRole> userRoles) {
		return users.saveAndFlush(User.create(name, EmailAddress.of(email), position.getId(), userRoles));
	}

	private long revision() {
		return jdbc.queryForObject("SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private static LocalOidcUser principal(User actor) {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", actor.getId().toString()));
		return new LocalOidcUser(actor.getId(), new DefaultOidcUser(Set.of(), token));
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

package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.Cookie;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.CsrfResponse;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ConfiguredApplicationTest
@Import(UserImportConfirmationConcurrencyTests.FixedClockConfiguration.class)
@Sql(statements = {
		"DELETE FROM user_import_confirmation_receipt",
		"UPDATE application_setup SET organisation_revision = 0, owner_user_id = NULL, "
				+ "job_role_id = NULL, team_id = NULL, step = 'COMPLETE' WHERE id = 1",
		"DELETE FROM user_identity",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportConfirmationConcurrencyTests extends PostgresIntegrationTest {

	private static final Instant RECEIPT_TIME = Instant.parse("2026-10-30T12:00:00Z");
	private static final String FIRST_KEY = "019b2000-0000-7000-8000-000000000201";
	private static final String SECOND_KEY = "019b2000-0000-7000-8000-000000000202";
	private static final long TIMEOUT_SECONDS = 10;

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired private MockMvc mockMvc;
	@Autowired private JsonMapper jsonMapper;
	@Autowired private JdbcTemplate jdbcTemplate;
	@Autowired private UserRepository userRepository;
	@Autowired private JobRoleRepository jobRoleRepository;
	@Autowired private TeamRepository teamRepository;
	@Autowired private PlatformTransactionManager transactionManager;
	@Autowired private PreviewLookupProbe previewLookupProbe;
	@Autowired private ReceiptLookupProbe receiptLookupProbe;
	@MockitoSpyBean private OrganisationWriteGuard organisationWriteGuard;

	private JobRole currentRole;
	private Team currentTeam;
	private User administrator;

	@BeforeEach
	void setUp() {
		previewLookupProbe.reset();
		receiptLookupProbe.reset();
		currentRole = jobRoleRepository.saveAndFlush(JobRole.create("Current Role"));
		currentTeam = teamRepository.saveAndFlush(Team.create("Current Team", "#112233"));
		administrator = ImportTestFixtures.createUser(positionRepository,
				"Concurrency Administrator",
				EmailAddress.of("concurrency-admin@example.com"),
				null,
				currentTeam.getId(),
				currentRole,
				Set.of(USER, ADMIN));
		administrator.completeProfile();
		administrator = userRepository.saveAndFlush(administrator);
	}

	@Test
	void sameActorKeyAndFingerprintRaceReturnsTwoEqual200ResponsesFromOneApplication() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session);

		RaceResult race = raceConfirmations(session, preview, FIRST_KEY, FIRST_KEY);

		assertThat(race.first().getResponse().getStatus()).isEqualTo(200);
		assertThat(race.second().getResponse().getStatus()).isEqualTo(200);
		assertThat(race.first().getResponse().getContentAsString())
				.isEqualTo(race.second().getResponse().getContentAsString());
		assertConfirmationBody(race.first(), preview.id());
		assertExactSingleApplication(preview, Set.of(UUID.fromString(FIRST_KEY)));
	}

	@Test
	void requestPausedAfterEmptyFastReceiptLookupReplaysTheFinishedWinner() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session);
		CountDownLatch loserMissedReceipt = new CountDownLatch(1);
		CountDownLatch releaseLoser = new CountDownLatch(1);
		AtomicReference<Thread> loserThread = new AtomicReference<>();
		receiptLookupProbe.pauseNextEmptyLookupOn(
				loserThread, loserMissedReceipt, releaseLoser);

		RaceResult race = finishWinnerWhileLoserIsPaused(
				session, preview, loserThread, loserMissedReceipt, releaseLoser);

		assertEqualSuccessfulResults(race, preview);
		assertExactSingleApplication(preview, Set.of(UUID.fromString(FIRST_KEY)));
	}

	@Test
	void requestPausedAfterEmptyFastReceiptLookupReplaysAfterTheSessionPreviewIsReplaced() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session);
		CountDownLatch loserMissedReceipt = new CountDownLatch(1);
		CountDownLatch releaseLoser = new CountDownLatch(1);
		AtomicReference<Thread> loserThread = new AtomicReference<>();
		receiptLookupProbe.pauseNextEmptyLookupOn(
				loserThread, loserMissedReceipt, releaseLoser);
		CsrfExchange loserCsrf = csrfExchange();
		CsrfExchange winnerCsrf = csrfExchange();
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<MvcResult> loser = executor.submit(() -> {
				loserThread.set(Thread.currentThread());
				return mockMvc.perform(
						confirmationRequest(session, preview, FIRST_KEY, loserCsrf)).andReturn();
			});
			await(loserMissedReceipt, "losing request to miss the fast receipt lookup");

			Future<MvcResult> winner = executor.submit(() -> mockMvc.perform(
					confirmationRequest(session, preview, FIRST_KEY, winnerCsrf)).andReturn());
			MvcResult winnerResult = winner.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			Preview replacement = createPreview(session);

			releaseLoser.countDown();
			MvcResult loserResult = loser.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

			RaceResult race = new RaceResult(winnerResult, loserResult);
			assertEqualSuccessfulResults(race, preview);
			assertExactSingleApplication(preview, Set.of(UUID.fromString(FIRST_KEY)));
			assertCurrentUnconfirmedPreview(session, replacement);
		}
		finally {
			releaseLoser.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS))
					.as("replacement-race executor terminates")
					.isTrue();
		}
	}

	@Test
	void requestWaitingToClaimThePreviewWhileTheWinnerCommitsReplaysTheWinner() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session);
		CountDownLatch loserCapturedPreview = new CountDownLatch(1);
		CountDownLatch releaseLoser = new CountDownLatch(1);
		AtomicReference<Thread> loserThread = new AtomicReference<>();
		previewLookupProbe.pauseNextLookupOn(
				loserThread, preview.id(), loserCapturedPreview, releaseLoser);

		RaceResult race = finishWinnerWhileLoserIsPaused(
				session, preview, loserThread, loserCapturedPreview, releaseLoser);

		assertEqualSuccessfulResults(race, preview);
		assertExactSingleApplication(preview, Set.of(UUID.fromString(FIRST_KEY)));
	}

	@Test
	void differentKeySamePreviewRaceReturnsOne200AndOne409FromOneApplication() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session);

		RaceResult race = raceConfirmations(session, preview, FIRST_KEY, SECOND_KEY);
		List<MvcResult> responses = List.of(race.first(), race.second());
		MvcResult success = responses.stream()
				.filter(result -> result.getResponse().getStatus() == 200)
				.findFirst().orElseThrow();
		MvcResult conflict = responses.stream()
				.filter(result -> result.getResponse().getStatus() == 409)
				.findFirst().orElseThrow();

		assertThat(responses).extracting(result -> result.getResponse().getStatus())
				.containsExactlyInAnyOrder(200, 409);
		assertConfirmationBody(success, preview.id());
		ObjectNode expectedConflict = jsonMapper.createObjectNode()
				.put("status", 409)
				.put("code", "IMPORT_PREVIEW_NOT_CONFIRMABLE")
				.put("message", "User import preview is not confirmable")
				.put("path", "/api/imports/users/previews/{previewId}/confirmations");
		assertThat(conflict.getResponse().getContentAsString())
				.isEqualTo(jsonMapper.writeValueAsString(expectedConflict));
		assertExactSingleApplication(
				preview, Set.of(UUID.fromString(FIRST_KEY), UUID.fromString(SECOND_KEY)));
	}

	private RaceResult raceConfirmations(
			MockHttpSession session,
			Preview preview,
			String firstKey,
			String secondKey) throws Exception {
		CountDownLatch holderHasLock = new CountDownLatch(1);
		CountDownLatch releaseHolder = new CountDownLatch(1);
		CountDownLatch requestAtLock = new CountDownLatch(1);
		AtomicReference<Thread> holderThread = new AtomicReference<>();
		CsrfExchange firstCsrf = csrfExchange();
		CsrfExchange secondCsrf = csrfExchange();
		OrganisationWriteGuard spyTarget = AopTestUtils.getUltimateTargetObject(organisationWriteGuard);
		doAnswer(invocation -> {
			if (Thread.currentThread() != holderThread.get()) {
				requestAtLock.countDown();
			}
			return invocation.callRealMethod();
		}).when(spyTarget).lock();

		ExecutorService executor = Executors.newFixedThreadPool(3);
		try {
			Future<?> holder = executor.submit(() -> {
				holderThread.set(Thread.currentThread());
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					organisationWriteGuard.lock();
					holderHasLock.countDown();
					await(releaseHolder, "release of the organisation-lock holder");
				});
			});
			await(holderHasLock, "organisation lock acquisition by the holder transaction");

			Future<MvcResult> first = executor.submit(() -> mockMvc.perform(
					confirmationRequest(session, preview, firstKey, firstCsrf)).andReturn());
			Future<MvcResult> second = executor.submit(() -> mockMvc.perform(
					confirmationRequest(session, preview, secondKey, secondCsrf)).andReturn());
			await(requestAtLock,
					"one HTTP confirmation to claim the session preview and reach organisation locking");
			releaseHolder.countDown();

			holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			return new RaceResult(
					first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
					second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		}
		finally {
			releaseHolder.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS))
					.as("concurrency executor terminates")
					.isTrue();
		}
	}

	private RaceResult finishWinnerWhileLoserIsPaused(
			MockHttpSession session,
			Preview preview,
			AtomicReference<Thread> loserThread,
			CountDownLatch loserPaused,
			CountDownLatch releaseLoser) throws Exception {
		CsrfExchange loserCsrf = csrfExchange();
		CsrfExchange winnerCsrf = csrfExchange();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<MvcResult> loser = executor.submit(() -> {
				loserThread.set(Thread.currentThread());
				return mockMvc.perform(confirmationRequest(session, preview, FIRST_KEY, loserCsrf)).andReturn();
			});
			await(loserPaused, "losing request to reach the controlled race point");
			Future<MvcResult> winner = executor.submit(() -> mockMvc.perform(
					confirmationRequest(session, preview, FIRST_KEY, winnerCsrf)).andReturn());
			MvcResult winnerResult = winner.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			releaseLoser.countDown();
			return new RaceResult(winnerResult, loser.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		}
		finally {
			releaseLoser.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS))
					.as("controlled concurrency executor terminates")
					.isTrue();
		}
	}

	private void assertEqualSuccessfulResults(RaceResult race, Preview preview) throws Exception {
		assertThat(race.first().getResponse().getStatus()).isEqualTo(200);
		assertThat(race.second().getResponse().getStatus()).isEqualTo(200);
		assertThat(race.first().getResponse().getContentAsString())
				.isEqualTo(race.second().getResponse().getContentAsString());
		assertConfirmationBody(race.first(), preview.id());
	}

	private Preview createPreview(MockHttpSession session) throws Exception {
		CsrfExchange csrf = csrfExchange();
		MvcResult draft = mockMvc.perform(withCsrf(multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", "users.csv", "text/csv", ("""
						Name,Email,Job,Manager,Team,Supplier,Admin
						Concurrent User,concurrent@example.com,Concurrent Role,concurrency-admin@example.com,Concurrent Team,,false
						""").getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session)
				.with(localLogin(administrator.getId())), csrf))
				.andExpect(status().isCreated())
				.andReturn();
		String location = draft.getResponse().getHeader(HttpHeaders.LOCATION);
		ObjectNode draftSettings = (ObjectNode) jsonMapper.readTree(settings());
		draftSettings.remove("firstRow");
		MvcResult saved = mockMvc.perform(withCsrf(put(location)
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, draft.getResponse().getHeader(HttpHeaders.ETAG))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsBytes(draftSettings)), csrf))
				.andExpect(status().isOk())
				.andReturn();
		MvcResult result = mockMvc.perform(withCsrf(post(location + "/previews")
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, saved.getResponse().getHeader(HttpHeaders.ETAG)), csrf))
				.andExpect(status().isCreated())
				.andReturn();
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		assertThat(body.get("confirmed").booleanValue()).isFalse();
		return new Preview(
				UUID.fromString(body.get("id").stringValue()),
				result.getResponse().getHeader(HttpHeaders.ETAG));
	}

	private void assertCurrentUnconfirmedPreview(MockHttpSession session, Preview preview) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/imports/users/previews/{previewId}", preview.id())
				.session(session)
				.with(localLogin(administrator.getId())))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		assertThat(body.get("id").stringValue()).isEqualTo(preview.id().toString());
		assertThat(body.get("confirmed").booleanValue()).isFalse();
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(preview.etag());
	}

	private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder confirmationRequest(
			MockHttpSession session,
			Preview preview,
			String key,
			CsrfExchange csrf) {
		return withCsrf(post("/api/imports/users/previews/{previewId}/confirmations", preview.id())
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, preview.etag())
				.header("Idempotency-Key", key), csrf);
	}

	private void assertConfirmationBody(MvcResult result, UUID previewId) throws Exception {
		ObjectNode expected = jsonMapper.createObjectNode()
				.put("previewId", previewId.toString())
				.put("organisationRevision", 1);
		expected.putObject("summary")
				.put("createdUsers", 1)
				.put("updatedUsers", 0)
				.put("createdJobRoles", 1)
				.put("createdTeams", 1);
		assertThat(result.getResponse().getContentAsString())
				.isEqualTo(jsonMapper.writeValueAsString(expected));
	}

	private void assertExactSingleApplication(Preview preview, Set<UUID> allowedKeys) {
		assertThat(jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class))
				.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app_user", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app_user_role", Long.class)).isEqualTo(3);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM team", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM job_role", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.query("""
				SELECT u.full_name, u.email, manager.email AS manager_email,
				       team.name AS team_name, job_role.name AS job_role_name,
				       u.supplier_name, u.onboarding_state,
				       string_agg(user_role.role, ',' ORDER BY user_role.role) AS roles
				FROM app_user u
				LEFT JOIN org_position position ON position.id = u.position_id
				LEFT JOIN app_user manager ON manager.position_id = position.manager_position_id
				LEFT JOIN team ON team.id = position.team_id
				LEFT JOIN job_role ON job_role.id = position.job_role_id
				JOIN app_user_role user_role ON user_role.user_id = u.id
				GROUP BY u.id, u.full_name, u.email, manager.email, team.name, job_role.name,
				         u.supplier_name, u.onboarding_state
				ORDER BY u.email
				""", (resultSet, row) -> new UserGraphRow(
				resultSet.getString("full_name"),
				resultSet.getString("email"),
				resultSet.getString("manager_email"),
				resultSet.getString("team_name"),
				resultSet.getString("job_role_name"),
				resultSet.getString("supplier_name"),
				resultSet.getString("onboarding_state"),
				resultSet.getString("roles"))))
				.containsExactly(
						new UserGraphRow("Concurrency Administrator", "concurrency-admin@example.com",
								null, "Current Team", "Current Role", null, "COMPLETE", "ADMIN,USER"),
						new UserGraphRow("Concurrent User", "concurrent@example.com",
								"concurrency-admin@example.com", "Concurrent Team", "Concurrent Role",
								null, "PROFILE_PENDING", "USER"));
		assertThat(jdbcTemplate.query("SELECT name, colour FROM team ORDER BY name",
				(resultSet, row) -> new TeamRow(resultSet.getString("name"), resultSet.getString("colour"))))
				.containsExactly(
						new TeamRow("Concurrent Team", "#ffffff"),
						new TeamRow("Current Team", "#112233"));
		assertThat(jdbcTemplate.queryForList("SELECT name FROM job_role ORDER BY name", String.class))
				.containsExactly("Concurrent Role", "Current Role");

		List<ReceiptRow> receipts = jdbcTemplate.query("""
				SELECT actor_id, idempotency_key, encode(request_fingerprint, 'hex') AS fingerprint,
				       preview_id, created_users, updated_users, created_job_roles, created_teams,
				       organisation_revision, created_at
				FROM user_import_confirmation_receipt
				""", (resultSet, row) -> new ReceiptRow(
				resultSet.getObject("actor_id", UUID.class),
				resultSet.getObject("idempotency_key", UUID.class),
				resultSet.getString("fingerprint"),
				resultSet.getObject("preview_id", UUID.class),
				resultSet.getInt("created_users"),
				resultSet.getInt("updated_users"),
				resultSet.getInt("created_job_roles"),
				resultSet.getInt("created_teams"),
				resultSet.getLong("organisation_revision"),
				resultSet.getTimestamp("created_at").toInstant()));
		assertThat(receipts).singleElement().satisfies(receipt -> {
			assertThat(receipt.actorId()).isEqualTo(administrator.getId());
			assertThat(receipt.idempotencyKey()).isIn(allowedKeys);
			assertThat(receipt.fingerprint()).isEqualTo(expectedFingerprint(preview.id(), preview.etag()));
			assertThat(receipt.previewId()).isEqualTo(preview.id());
			assertThat(receipt.createdUsers()).isEqualTo(1);
			assertThat(receipt.updatedUsers()).isZero();
			assertThat(receipt.createdJobRoles()).isEqualTo(1);
			assertThat(receipt.createdTeams()).isEqualTo(1);
			assertThat(receipt.organisationRevision()).isEqualTo(1);
			assertThat(receipt.createdAt()).isEqualTo(RECEIPT_TIME);
		});
	}

	private CsrfExchange csrfExchange() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(
				result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		return new CsrfExchange(response, result.getResponse().getCookie("XSRF-TOKEN"));
	}

	private static <T extends org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<T>> T
			withCsrf(T request, CsrfExchange csrf) {
		request.cookie(csrf.cookie());
		request.header(csrf.response().headerName(), csrf.response().token());
		return request;
	}

	private static void await(CountDownLatch latch, String description) {
		try {
			assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).as(description).isTrue();
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new AssertionError("Interrupted while waiting for " + description, exception);
		}
	}

	private static String expectedFingerprint(UUID previewId, String etag) {
		MessageDigest digest = sha256();
		digest.update((byte) 1);
		updateFramed(digest, previewId.toString());
		updateFramed(digest, etag);
		return HexFormat.of().formatHex(digest.digest());
	}

	private static void updateFramed(MessageDigest digest, String value) {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
		digest.update(bytes);
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static String settings() {
		return """
				{
				  "firstRow": "HEADER",
				  "mappings": {
				    "fullNameTemplate": "{Name}",
				    "emailTemplate": "{Email}",
				    "jobRoleNameTemplate": "{Job}",
				    "managerEmailTemplate": "{Manager}",
				    "teamNameTemplate": "{Team}",
				    "supplierNameTemplate": "{Supplier}",
				    "isAdminColumn": "Admin"
				  },
				  "existingEmailStrategy": "ERROR"
				}
				""";
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-30T10:00:00Z");
		OidcIdToken token = new OidcIdToken("confirmation-concurrency-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(
				userId, new DefaultOidcUser(Set.of(), token)));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock confirmationClock() {
			return Clock.fixed(RECEIPT_TIME, ZoneOffset.UTC);
		}

		@Bean
		PreviewLookupProbe previewLookupProbe() {
			return new PreviewLookupProbe();
		}

		@Bean
		PreviewLookupAspect previewLookupAspect(PreviewLookupProbe probe) {
			return new PreviewLookupAspect(probe);
		}

		@Bean
		ReceiptLookupProbe receiptLookupProbe() {
			return new ReceiptLookupProbe();
		}

		@Bean
		ReceiptLookupAspect receiptLookupAspect(ReceiptLookupProbe probe) {
			return new ReceiptLookupAspect(probe);
		}
	}

	static final class PreviewLookupProbe {

		private final AtomicReference<PreviewLookupPause> pause = new AtomicReference<>();

		void pauseNextLookupOn(
				AtomicReference<Thread> thread,
				UUID previewId,
				CountDownLatch captured,
				CountDownLatch release) {
			pause.set(new PreviewLookupPause(
					thread, previewId, captured, release, new AtomicBoolean(true)));
		}

		void beforeClaim(UUID previewId) {
			PreviewLookupPause current = pause.get();
			if (current == null
					|| Thread.currentThread() != current.thread().get()
					|| !current.first().compareAndSet(true, false)) {
				return;
			}
			assertThat(previewId).isEqualTo(current.previewId());
			current.captured().countDown();
			await(current.release(), "release after the winner commits");
		}

		void reset() {
			pause.set(null);
		}
	}

	static final class ReceiptLookupProbe {

		private final AtomicReference<ReceiptLookupPause> pause = new AtomicReference<>();

		void pauseNextEmptyLookupOn(
				AtomicReference<Thread> thread,
				CountDownLatch missed,
				CountDownLatch release) {
			pause.set(new ReceiptLookupPause(thread, missed, release, new AtomicBoolean(true)));
		}

		void afterLookup(Object found) {
			ReceiptLookupPause current = pause.get();
			if (current == null
					|| Thread.currentThread() != current.thread().get()
					|| !current.first().compareAndSet(true, false)) {
				return;
			}
			assertThat(found).isEqualTo(Optional.empty());
			current.missed().countDown();
			await(current.release(), "release after the winner finishes");
		}

		void reset() {
			pause.set(null);
		}
	}

	@Aspect
	static final class PreviewLookupAspect {

		private final PreviewLookupProbe probe;

		PreviewLookupAspect(PreviewLookupProbe probe) {
			this.probe = probe;
		}

		@Around("execution(* com.jm.simpleorgchart.userimport.UserImportWorkflowSession.withCurrentPreview(..))")
		Object captureClaim(ProceedingJoinPoint invocation) throws Throwable {
			probe.beforeClaim(invocation.getArgs()[1] instanceof UUID previewId ? previewId : null);
			return invocation.proceed();
		}
	}

	@Aspect
	static final class ReceiptLookupAspect {

		private final ReceiptLookupProbe probe;

		ReceiptLookupAspect(ReceiptLookupProbe probe) {
			this.probe = probe;
		}

		@Around("bean(userImportConfirmationReceiptRepository) && execution(* findById(..))")
		Object captureLookup(ProceedingJoinPoint invocation) throws Throwable {
			Object found = invocation.proceed();
			probe.afterLookup(found);
			return found;
		}
	}

	private record PreviewLookupPause(
			AtomicReference<Thread> thread,
			UUID previewId,
			CountDownLatch captured,
			CountDownLatch release,
			AtomicBoolean first) {
	}

	private record ReceiptLookupPause(
			AtomicReference<Thread> thread,
			CountDownLatch missed,
			CountDownLatch release,
			AtomicBoolean first) {
	}

	private record Preview(UUID id, String etag) {
	}

	private record CsrfExchange(CsrfResponse response, Cookie cookie) {
	}

	private record RaceResult(MvcResult first, MvcResult second) {
	}

	private record UserGraphRow(
			String fullName,
			String email,
			String managerEmail,
			String teamName,
			String jobRoleName,
			String supplierName,
			String onboardingState,
			String roles) {
	}

	private record TeamRow(String name, String colour) {
	}

	private record ReceiptRow(
			UUID actorId,
			UUID idempotencyKey,
			String fingerprint,
			UUID previewId,
			int createdUsers,
			int updatedUsers,
			int createdJobRoles,
			int createdTeams,
			long organisationRevision,
			Instant createdAt) {
	}
}

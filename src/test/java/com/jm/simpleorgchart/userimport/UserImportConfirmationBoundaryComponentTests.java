package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.CsrfResponse;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ConfiguredApplicationTest
@Sql(statements = {
		"DELETE FROM user_import_confirmation_receipt",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportConfirmationBoundaryComponentTests extends PostgresIntegrationTest {

	private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final String IDEMPOTENCY_KEY = "00000000-0000-0000-0000-000000000021";
	private static final String PRIVATE_IDEMPOTENCY_KEY = "c0ffee00-0000-4000-8000-000000000021";
	private static final String IF_MATCH = "\"preview-etag\"";
	private static final String LOG_PREFIX = "operation=user_import_confirmation ";
	private static final String PRIVATE_NAME = "Private Confirmation Person 7f3a";
	private static final String PRIVATE_EMAIL = "private-confirmation-7f3a@example.test";
	private static final String PRIVATE_ROLE = "Private Confirmation Role 7f3a";
	private static final String PRIVATE_RECEIPT_CONSTRAINT = "test_reject_private_confirmation_receipt";

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;
	@Autowired UserRepository userRepository;
	@Autowired JobRoleRepository jobRoleRepository;
	@Autowired JdbcTemplate jdbcTemplate;
	@MockitoSpyBean UserImportConfirmationService confirmationService;
	@MockitoSpyBean UserImportConfirmationApplier applier;

	private User administrator;
	private JobRole boundaryRole;

	@BeforeEach
	void setUp() {
		boundaryRole = jobRoleRepository.saveAndFlush(JobRole.create("Boundary Role"));
		administrator = userRepository.saveAndFlush(ImportTestFixtures.createUser(positionRepository,
				"Boundary Administrator",
				EmailAddress.of("boundary-admin@example.com"),
				null,
				null,
				boundaryRole,
				Set.of(UserRole.USER, UserRole.ADMIN)));
		clearInvocations(confirmationService);
		reset(applier);
	}

	@Test
	void bodyBoundaryDoesNotPreemptAuthenticationAuthorizationOrCsrf() throws Exception {
		User nonAdministrator = userRepository.saveAndFlush(ImportTestFixtures.createUser(positionRepository,
				"Boundary User",
				EmailAddress.of("boundary-user@example.com"),
				null,
				null,
				boundaryRole,
				Set.of(UserRole.USER)));

		mockMvc.perform(post("/api/imports/users/previews/{previewId}/confirmations", PREVIEW_ID)
				.content("anonymous-body"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(withRawCsrfHeader(
				post("/api/imports/users/previews/{previewId}/confirmations", PREVIEW_ID)
						.with(localLogin(nonAdministrator)))
				.header("If-Match", IF_MATCH)
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.content("non-admin-body"))
				.andExpect(status().isForbidden());
		mockMvc.perform(confirmation(PREVIEW_ID.toString())
				.header("If-Match", IF_MATCH)
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.content("missing-csrf-body"))
				.andExpect(status().isForbidden());

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@Test
	void formParameterCsrfCannotConsumeAConfirmationBodyBeforeItIsRejected() throws Exception {
		CsrfExchange csrf = csrfExchange();
		String form = URLEncoder.encode(csrf.response().parameterName(), StandardCharsets.UTF_8)
				+ "=" + URLEncoder.encode(csrf.response().token(), StandardCharsets.UTF_8);

		mockMvc.perform(confirmation(PREVIEW_ID.toString())
				.cookie(csrf.cookie())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.content(form))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@Test
	void multipartConfirmationBodyIsRejectedBeforeTheService() throws Exception {
		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(validMultipartConfirmation()
					.file(new MockMultipartFile("unexpected", "secret.txt", MediaType.TEXT_PLAIN_VALUE,
							"multipart-private-value".getBytes(StandardCharsets.UTF_8))))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

			verify(confirmationService, never()).confirm(any(), any(), any(), any());
			assertSingleFailedEvent(logs, "multipart-private-value");
		}
	}

	@Test
	void chunkedUnknownLengthConfirmationBodyIsRejectedBeforeTheService() throws Exception {
		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(validConfirmation(PREVIEW_ID.toString())
					.header("Transfer-Encoding", "chunked")
					.contentType(MediaType.TEXT_PLAIN)
					.content("chunked-private-value"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

			verify(confirmationService, never()).confirm(any(), any(), any(), any());
			assertSingleFailedEvent(logs, "chunked-private-value");
		}
	}

	@Test
	void malformedPreviewIdLogsOneSanitizedFailedBoundaryEvent() throws Exception {
		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(validConfirmation("not-a-private-preview-id"))
					.andExpect(status().isBadRequest());

			verify(confirmationService, never()).confirm(any(), any(), any(), any());
			assertSingleFailedEvent(logs, "not-a-private-preview-id");
		}
	}

	@Test
	void missingIfMatchLogsOneSanitizedFailedBoundaryEvent() throws Exception {
		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(withRawCsrfHeader(confirmation(PREVIEW_ID.toString()))
					.header("Idempotency-Key", IDEMPOTENCY_KEY))
					.andExpect(status().isPreconditionRequired());

			verify(confirmationService, never()).confirm(any(), any(), any(), any());
			assertSingleFailedEvent(logs, PREVIEW_ID.toString(), IDEMPOTENCY_KEY);
		}
	}

	@Test
	void malformedHeadersLogOneSanitizedFailedBoundaryEvent() throws Exception {
		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(withRawCsrfHeader(confirmation(PREVIEW_ID.toString()))
					.header("If-Match", "W/\"private-etag\"")
					.header("Idempotency-Key", "private-idempotency-key"))
					.andExpect(status().isBadRequest());

			verify(confirmationService, never()).confirm(any(), any(), any(), any());
			assertSingleFailedEvent(logs,
					PREVIEW_ID.toString(), "W/\"private-etag\"", "private-idempotency-key");
		}
	}

	@Test
	void unexpectedFailureUsesFixedEnvelopeAndNeverReachesGlobalLogs() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult preview = validCreate(session);
		JsonNode previewBody = jsonMapper.readTree(preview.getResponse().getContentAsByteArray()).get("preview");
		String previewId = previewBody.get("id").stringValue();
		String etag = preview.getResponse().getHeader("ETag");
		String messageSecret = "unexpected-confirmation-secret-2b9d";
		String causeSecret = "unexpected-confirmation-cause-secret-74af";
		doThrow(new IllegalStateException(messageSecret, new RuntimeException(causeSecret)))
				.when(applier).confirm(any());
		clearInvocations(confirmationService);

		try (GlobalLogCapture logs = new GlobalLogCapture()) {
			mockMvc.perform(withRawCsrfHeader(confirmation(previewId)
					.session(session))
					.header("If-Match", etag)
					.header("Idempotency-Key", IDEMPOTENCY_KEY))
					.andExpect(status().isInternalServerError())
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
					.andExpect(jsonPath("$.code").value("IMPORT_CONFIRMATION_FAILED"))
					.andExpect(jsonPath("$.message").value("User import confirmation failed"));

			assertSingleFailedEvent(logs, previewId, etag, IDEMPOTENCY_KEY, messageSecret, causeSecret);
			assertThat(logs.allOutput()).doesNotContain(messageSecret, causeSecret);
		}
	}

	@Test
	void confirmationFailureSuppressesPrivateJdbcDiagnosticsWithoutDisablingUnrelatedDiagnostics() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult preview = privateCreate(session);
		JsonNode previewBody = jsonMapper.readTree(preview.getResponse().getContentAsByteArray()).get("preview");
		String previewId = previewBody.get("id").stringValue();
		String etag = preview.getResponse().getHeader("ETag");
		String fingerprint = HexFormat.of().formatHex(ConfirmationFingerprint.from(
				UUID.fromString(previewId), StrongEtag.parse(etag)).bytes());
		jdbcTemplate.execute("ALTER TABLE user_import_confirmation_receipt ADD CONSTRAINT "
				+ PRIVATE_RECEIPT_CONSTRAINT + " CHECK (idempotency_key <> '"
				+ PRIVATE_IDEMPOTENCY_KEY + "') NOT VALID");
		clearInvocations(confirmationService, applier);

		try {
			try (GlobalLogCapture logs = new GlobalLogCapture()) {
					String callThread = Thread.currentThread().getName();
				mockMvc.perform(withRawCsrfHeader(confirmation(previewId)
						.session(session))
						.header("If-Match", etag)
						.header("Idempotency-Key", PRIVATE_IDEMPOTENCY_KEY))
						.andExpect(status().isInternalServerError())
						.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
						.andExpect(jsonPath("$.code").value("IMPORT_CONFIRMATION_FAILED"))
						.andExpect(jsonPath("$.message").value("User import confirmation failed"));

				assertSingleFailedEvent(logs,
						PRIVATE_NAME,
						PRIVATE_EMAIL,
						PRIVATE_ROLE,
						administrator.getId().toString(),
						previewId,
						etag,
						PRIVATE_IDEMPOTENCY_KEY,
						fingerprint,
						PRIVATE_RECEIPT_CONSTRAINT);
				assertThat(logs.events())
						.noneMatch(event -> event.getLoggerName().equals("org.hibernate.orm.jdbc.error"));
					assertThat(logs.events())
							.filteredOn(event -> event.getFormattedMessage().startsWith(LOG_PREFIX))
							.singleElement()
							.satisfies(event -> assertThat(event.getThreadName()).isEqualTo(callThread));

					logs.clear();
					assertThatThrownBy(() -> jobRoleRepository.saveAndFlush(JobRole.create("Boundary Role")))
							.isInstanceOf(DataIntegrityViolationException.class);
					assertThat(logs.events())
							.filteredOn(event -> event.getLoggerName().equals("org.hibernate.orm.jdbc.error"))
							.isNotEmpty()
							.allSatisfy(event -> assertThat(event.getThreadName()).isEqualTo(callThread));
			}
			assertThat(jdbcTemplate.queryForObject(
					"SELECT count(*) FROM app_user WHERE email = ?", Long.class, PRIVATE_EMAIL)).isZero();
			assertThat(jdbcTemplate.queryForObject(
					"SELECT count(*) FROM user_import_confirmation_receipt", Long.class)).isZero();
			assertThat(jdbcTemplate.queryForObject(
					"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class)).isZero();
		}
		finally {
			jdbcTemplate.execute("ALTER TABLE user_import_confirmation_receipt DROP CONSTRAINT IF EXISTS "
					+ PRIVATE_RECEIPT_CONSTRAINT);
		}
	}

	private MockHttpServletRequestBuilder validConfirmation(String previewId) throws Exception {
		return withRawCsrfHeader(confirmation(previewId))
				.header("If-Match", IF_MATCH)
				.header("Idempotency-Key", IDEMPOTENCY_KEY);
	}

	private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
			validMultipartConfirmation() throws Exception {
		return withRawCsrfHeader(
				multipart("/api/imports/users/previews/{previewId}/confirmations", PREVIEW_ID)
						.with(localLogin(administrator)))
				.header("If-Match", IF_MATCH)
				.header("Idempotency-Key", IDEMPOTENCY_KEY);
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T withRawCsrfHeader(T request) throws Exception {
		CsrfExchange csrf = csrfExchange();
		request.cookie(csrf.cookie());
		request.header(csrf.response().headerName(), csrf.response().token());
		return request;
	}

	private MockHttpServletRequestBuilder confirmation(String previewId) {
		return post("/api/imports/users/previews/{previewId}/confirmations", previewId)
				.with(localLogin(administrator));
	}

	private MvcResult validCreate(
			MockHttpSession session) throws Exception {
		return createPreview(session, "users.csv",
				"Name,Email,Role,Admin\nImported,imported-boundary@example.com,Imported Role,false\n",
				"""
						{"firstRow":"HEADER","mappings":{"fullNameTemplate":"{Name}",
						"emailTemplate":"{Email}","jobRoleNameTemplate":"{Role}",
						"managerEmailTemplate":null,"teamNameTemplate":null,"supplierNameTemplate":null,
						"isAdminColumn":"Admin"},"existingEmailStrategy":"ERROR"}
						""");
	}

	private MvcResult privateCreate(
			MockHttpSession session) throws Exception {
		return createPreview(session, "private-users.csv",
				"Name,Email,Role,Admin\n" + PRIVATE_NAME + "," + PRIVATE_EMAIL + ","
						+ PRIVATE_ROLE + ",false\n",
				"""
						{"firstRow":"HEADER","mappings":{"fullNameTemplate":"{Name}",
						"emailTemplate":"{Email}","jobRoleNameTemplate":"{Role}",
						"managerEmailTemplate":null,"teamNameTemplate":null,"supplierNameTemplate":null,
						"isAdminColumn":"Admin"},"existingEmailStrategy":"ERROR"}
						""");
	}

	private MvcResult createPreview(
			MockHttpSession session,
			String filename,
			String csv,
			String settingsJson) throws Exception {
		MvcResult draft = mockMvc.perform(withRawCsrfHeader(multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", filename, "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session)
				.with(localLogin(administrator))))
				.andExpect(status().isCreated()).andReturn();
		String location = draft.getResponse().getHeader("Location");
		ObjectNode draftSettings = (ObjectNode) jsonMapper.readTree(settingsJson);
		draftSettings.remove("firstRow");
		MvcResult saved = mockMvc.perform(withRawCsrfHeader(put(location)
				.session(session).with(localLogin(administrator))
				.header("If-Match", draft.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsBytes(draftSettings))))
				.andExpect(status().isOk()).andReturn();
		return mockMvc.perform(withRawCsrfHeader(post(location + "/previews")
				.session(session).with(localLogin(administrator))
				.header("If-Match", saved.getResponse().getHeader("ETag"))))
				.andExpect(status().isCreated()).andReturn();
	}

	private CsrfExchange csrfExchange() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		return new CsrfExchange(response, result.getResponse().getCookie("XSRF-TOKEN"));
	}

	private static RequestPostProcessor localLogin(User user) {
		Instant now = Instant.parse("2026-10-29T10:00:00Z");
		OidcIdToken token = new OidcIdToken("boundary-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		LocalOidcUser principal = new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), token));
		return oidcLogin().oidcUser(principal).clientRegistration(clientRegistration());
	}

	private static ClientRegistration clientRegistration() {
		return ClientRegistration.withRegistrationId("simple-org-chart")
				.clientId("simple-org-chart")
				.clientSecret("secret")
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
				.redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
				.scope("openid", "profile", "email")
				.authorizationUri("https://browser.example.test/authorize")
				.tokenUri("http://oidc:8080/token")
				.userInfoUri("http://oidc:8080/userinfo")
				.userNameAttributeName("sub")
				.jwkSetUri("http://oidc:8080/jwks")
				.issuerUri("https://issuer.example.test")
				.providerConfigurationMetadata(Map.of("end_session_endpoint", "https://browser.example.test/logout"))
				.clientName("Simple Org Chart")
				.build();
	}

	private static void assertSingleFailedEvent(GlobalLogCapture logs, String... forbidden) {
		assertThat(logs.confirmationEvents()).singleElement().satisfies(message ->
				assertThat(message).matches("operation=user_import_confirmation outcome=failed elapsedMs=\\d+"));
		assertThat(logs.allOutput()).doesNotContain(forbidden);
	}

	private record CsrfExchange(CsrfResponse response, Cookie cookie) {
	}

	private static final class GlobalLogCapture implements AutoCloseable {

		private final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
		private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

		private GlobalLogCapture() {
			appender.start();
			root.addAppender(appender);
		}

		private List<String> confirmationEvents() {
			return appender.list.stream()
					.map(ILoggingEvent::getFormattedMessage)
					.filter(message -> message.startsWith(LOG_PREFIX))
					.toList();
		}

		private String allOutput() {
			return appender.list.stream()
					.map(event -> event.getLoggerName() + " " + event.getFormattedMessage() + System.lineSeparator()
							+ ThrowableProxyUtil.asString(event.getThrowableProxy()))
					.collect(Collectors.joining(System.lineSeparator()));
		}

		private List<ILoggingEvent> events() {
			return List.copyOf(appender.list);
		}

		private void clear() {
			appender.list.clear();
		}

		@Override
		public void close() {
			root.detachAppender(appender);
			appender.stop();
		}
	}
}

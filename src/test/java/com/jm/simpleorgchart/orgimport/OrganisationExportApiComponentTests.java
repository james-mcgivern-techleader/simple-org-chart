package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.UserIdentity;
import com.jm.simpleorgchart.auth.UserIdentityRepository;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Import(OrganisationExportApiComponentTests.FixedClockConfiguration.class)
@Sql(statements = {
		"UPDATE application_setup SET step = 'COMPLETE', owner_user_id = NULL, job_role_id = NULL, team_id = NULL WHERE id = 1",
		"DELETE FROM user_identity",
		"DELETE FROM app_user_role",
		"DELETE FROM app_user",
		"DELETE FROM job_role",
		"DELETE FROM team"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationExportApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private UserIdentityRepository identityRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void clearSetupState() {
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 0 WHERE id = 1");
	}

	@Test
	void exportsStablePrettyPortableJsonWithoutChangingOrExposingAnAttachedIdentity() throws Exception {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		User administrator = userRepository.saveAndFlush(User.create("Admin", EmailAddress.of("admin@example.com"),
				null, null, role, Set.of(UserRole.USER, UserRole.ADMIN)));
		UserIdentity identity = identityRepository.saveAndFlush(UserIdentity.link(administrator,
				"https://issuer.example.test/private", "private-subject-value"));

		String bytes;
		try (AuditLogCapture logs = new AuditLogCapture()) {
			bytes = mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(administrator))))
					.andExpect(status().isOk())
					.andExpect(content().contentType("application/json;charset=UTF-8"))
					.andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(header().string("Content-Disposition",
							"attachment; filename=\"simple-org-chart-2026-11-06T142530Z.json\""))
					.andExpect(content().string("""
						{
						  "orgVersion" : 1,
						  "teams" : [ ],
						  "jobRoles" : [ {
						    "name" : "Engineer"
						  } ],
						  "people" : [ {
						    "fullName" : "Admin",
						    "email" : "admin@example.com",
						    "jobRole" : "Engineer",
						    "team" : null,
						    "managerEmail" : null,
						    "supplierName" : null,
						    "administrator" : true
						  } ]
						}
						"""))
					.andReturn().getResponse().getContentAsString();
			assertThat(logs.messages()).noneMatch(message -> message.contains("private-subject-value")
					|| message.contains("https://issuer.example.test/private")
					|| message.contains(identity.getId().toString()));
		}

		assertThat(identityRepository.findById(identity.getId()).orElseThrow().getSubject())
				.isEqualTo("private-subject-value");
		assertThat(bytes).doesNotContain(identity.getId().toString(), "private-subject-value",
				"https://issuer.example.test/private", administrator.getId().toString(), "PROFILE_PENDING");
	}

	@Test
	void rejectsAnonymousAndNonAdministratorCallers() throws Exception {
		mockMvc.perform(get("/api/organisation-export"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		User user = userRepository.saveAndFlush(User.provision("Reader", EmailAddress.of("reader@example.com"),
				Set.of(UserRole.USER)));
		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(user))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void reportsOnlyTheIncompleteProfileCount() throws Exception {
		User administrator = userRepository.saveAndFlush(User.provision("Hidden Name", EmailAddress.of("hidden@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));

		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(administrator))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(5)))
				.andExpect(jsonPath("$.code").value("ORGANISATION_EXPORT_INCOMPLETE_PROFILES"))
				.andExpect(jsonPath("$.incompleteProfiles").value(1))
				.andExpect(content().string(not(containsString("Hidden Name"))))
				.andExpect(content().string(not(containsString("hidden@example.com"))));
	}

	@Test
	void requiresCompletedSetupBeforeExport() throws Exception {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		User administrator = userRepository.saveAndFlush(User.create("Admin", EmailAddress.of("admin@example.com"),
				null, null, role, Set.of(UserRole.USER, UserRole.ADMIN)));
		jdbcTemplate.update("""
				UPDATE application_setup
				SET owner_user_id = ?, job_role_id = ?, step = 'PROFILE'
				WHERE id = 1
				""", administrator.getId(), role.getId());

		mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(administrator))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"teams", "jobRoles", "people"})
	void exportsOneThousandPerArrayAndRejectsOneThousandAndOneWithCountsOnly(String overflowing) throws Exception {
		jdbcTemplate.update("INSERT INTO team (id, name) SELECT gen_random_uuid(), 'Private team ' || n FROM generate_series(1, 1000) n");
		jdbcTemplate.update("INSERT INTO job_role (id, name) SELECT gen_random_uuid(), 'Private role ' || n FROM generate_series(1, 1000) n");
		JobRole role = jobRoleRepository.findAll().getFirst();
		jdbcTemplate.update("""
				INSERT INTO app_user (id, full_name, email, job_role_id, onboarding_state)
				SELECT gen_random_uuid(), 'Private person ' || n, 'private' || n || '@example.com', ?, 'COMPLETE'
				FROM generate_series(1, 999) n
				""", role.getId());
		User administrator = userRepository.saveAndFlush(User.create("Admin", EmailAddress.of("admin@example.com"),
				null, null, role, Set.of(UserRole.USER, UserRole.ADMIN)));
		byte[] bytes = mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(administrator))))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(bytes.length).isLessThanOrEqualTo(5_000_000);
		var accepted = (OrganisationJsonParseResult.Accepted) new OrganisationJsonParser().parse(bytes);
		assertThat(accepted.document().teams()).hasSize(1000);
		assertThat(accepted.document().jobRoles()).hasSize(1000);
		assertThat(accepted.document().people()).hasSize(1000);
		assertThat(new OrganisationDocumentValidator().validate(accepted.document())).isEmpty();

		switch (overflowing) {
			case "teams" -> jdbcTemplate.update("INSERT INTO team (id, name) VALUES (gen_random_uuid(), 'Private overflow team')");
			case "jobRoles" -> jdbcTemplate.update("INSERT INTO job_role (id, name) VALUES (gen_random_uuid(), 'Private overflow role')");
			case "people" -> userRepository.saveAndFlush(User.create("Private overflow person", EmailAddress.of("overflow@example.com"),
					null, null, role, Set.of(UserRole.USER)));
			default -> throw new AssertionError("Unexpected array");
		}
		try (AuditLogCapture logs = new AuditLogCapture()) {
			mockMvc.perform(get("/api/organisation-export").with(oidcLogin().oidcUser(principal(administrator))))
					.andExpect(status().isConflict())
					.andExpect(header().doesNotExist("Content-Disposition"))
					.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(7)))
					.andExpect(jsonPath("$.code").value("ORGANISATION_EXPORT_LIMIT_EXCEEDED"))
					.andExpect(jsonPath("$.message").value("Organisation export exceeds the portable JSON limits"))
					.andExpect(jsonPath("$.people").value(overflowing.equals("people") ? 1001 : 1000))
					.andExpect(jsonPath("$.teams").value(overflowing.equals("teams") ? 1001 : 1000))
					.andExpect(jsonPath("$.jobRoles").value(overflowing.equals("jobRoles") ? 1001 : 1000))
					.andExpect(content().string(not(containsString("Private"))))
					.andExpect(content().string(not(containsString("@example.com"))));
			assertThat(logs.messages()).noneMatch(message -> message.contains("Private") || message.contains("@example.com"));
		}
	}

	private static LocalOidcUser principal(User user) {
		Instant now = Instant.parse("2026-11-06T14:20:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), idToken));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfiguration {
		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-11-06T14:25:30Z"), ZoneOffset.UTC);
		}
	}

	private static final class AuditLogCapture implements AutoCloseable {
		private final Logger logger = (Logger) LoggerFactory.getLogger(OrganisationDataAudit.class);
		private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

		private AuditLogCapture() {
			appender.start();
			logger.addAppender(appender);
		}

		private List<String> messages() {
			return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
		}

		@Override
		public void close() {
			logger.detachAppender(appender);
			appender.stop();
		}
	}
}

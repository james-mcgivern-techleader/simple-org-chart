package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.CsrfResponse;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.team.TeamService;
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
@Import(UserImportConfirmationApiComponentTests.FixedClockConfiguration.class)
@Sql(statements = {
		"DELETE FROM user_import_confirmation_receipt",
		"DELETE FROM user_identity",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportConfirmationApiComponentTests extends PostgresIntegrationTest {

	private static final Instant RECEIPT_TIME = Instant.parse("2026-10-30T12:00:00Z");
	private static final String FIRST_KEY = "019b2000-0000-7000-8000-000000000101";
	private static final String SECOND_KEY = "019b2000-0000-7000-8000-000000000102";

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired private MockMvc mockMvc;
	@Autowired private JsonMapper jsonMapper;
	@Autowired private JdbcTemplate jdbcTemplate;
	@Autowired private UserRepository userRepository;
	@Autowired private JobRoleRepository jobRoleRepository;
	@Autowired private TeamRepository teamRepository;
	@Autowired private TeamService teamService;

	private JobRole currentRole;
	private Team currentTeam;
	private User administrator;

	@BeforeEach
	void setUp() {
		currentRole = jobRoleRepository.saveAndFlush(JobRole.create("Current Role"));
		currentTeam = teamRepository.saveAndFlush(Team.create("Current Team", "#112233"));
		administrator = ImportTestFixtures.createUser(positionRepository,
				"API Administrator",
				EmailAddress.of("api-admin@example.com"),
				null,
				currentTeam.getId(),
				currentRole,
				Set.of(USER, ADMIN));
		administrator.completeProfile();
		administrator = userRepository.saveAndFlush(administrator);
	}

	@AfterEach
	void removeRollbackTrigger() {
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_fail_confirmation_receipt ON user_import_confirmation_receipt");
		jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_fail_confirmation_receipt()");
	}

	@Test
	void confirmationAppliesTheExactGraphOnceAndTransitionsTheConfirmedPreviewEtag() throws Exception {
		User existing = existingUser(
				"Existing User", "existing@example.com", administrator.getId(), Set.of(USER));
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Updated Existing,existing@example.com,Principal Engineer,lead@example.com,Platform,Partner,true
				Report,report@example.com,Principal Engineer,manager@example.com,Platform,Delivery Partner,false
				Manager,manager@example.com,Principal Engineer,lead@example.com,Platform,,false
				Lead,lead@example.com,Principal Engineer,api-admin@example.com,Platform,,false
				""", "REPLACE");
		JsonNode summary = preview.body().get("summary");
		assertThat(summary.get("totalRows").intValue()).isEqualTo(4);
		assertThat(summary.get("createRows").intValue()).isEqualTo(3);
		assertThat(summary.get("replaceRows").intValue()).isEqualTo(1);
		assertThat(summary.get("newTeams").intValue()).isEqualTo(1);
		assertThat(summary.get("newJobRoles").intValue()).isEqualTo(1);

		MvcResult confirmation = confirm(session, preview, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(confirmation, preview.id(), 3, 1, 1, 1, 1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(DISTINCT person_id) FROM directory_person_search_chunk WHERE scope='DIRECTORY' AND document @@ to_tsquery('simple', 'platform:* & principal:*')", Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?", String.class, existing.getId())).contains("Updated Existing", "Lead");


		assertThat(userGraph()).containsExactly(
				new UserGraphRow("API Administrator", "api-admin@example.com", null,
						"Current Team", "Current Role", null, "COMPLETE", "ADMIN,USER"),
				new UserGraphRow("Updated Existing", "existing@example.com", "lead@example.com",
						"Platform", "Principal Engineer", "Partner", "COMPLETE", "ADMIN,USER"),
				new UserGraphRow("Lead", "lead@example.com", "api-admin@example.com",
						"Platform", "Principal Engineer", null, "PROFILE_PENDING", "USER"),
				new UserGraphRow("Manager", "manager@example.com", "lead@example.com",
						"Platform", "Principal Engineer", null, "PROFILE_PENDING", "USER"),
				new UserGraphRow("Report", "report@example.com", "manager@example.com",
						"Platform", "Principal Engineer", "Delivery Partner", "PROFILE_PENDING", "USER"));
		assertThat(teams()).containsExactly(
				new TeamRow("Current Team", "#112233"),
				new TeamRow("Platform", "#ffffff"));
		assertThat(jobRoles()).containsExactly("Current Role", "Principal Engineer");
		assertThat(existing.getId()).isNotNull();
		assertReceipt(preview, FIRST_KEY, 3, 1, 1, 1, 1);

		MvcResult confirmedPreview = getPreview(session, preview.id())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.confirmed").value(true))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andExpect(jsonPath("$.preview.stale").value(true))
				.andReturn();
		assertPreviewEtag(confirmedPreview, preview.id(), 0, 1, true);
		assertThat(confirmedPreview.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(preview.etag());
		mockMvc.perform(get("/api/imports/users/workflow")
				.session(session)
				.with(localLogin(administrator.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kind").value("preview"))
				.andExpect(jsonPath("$.preview.id").value(preview.id().toString()))
				.andExpect(jsonPath("$.preview.confirmed").value(true))
				.andExpect(jsonPath("$.preview.confirmable").value(false));
	}

	@Test
	void staleValidPreviewRegeneratesFromRetainedStateAndTheReplacementCanBeConfirmed() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview original = createPreview(
				session, changingCsv("Regenerated User", "regenerated@example.com"), "ERROR");
		teamService.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Intervening Team", "#abcdef");
		String currentEtag = getPreview(session, original.id())
				.andExpect(status().isOk())
				.andReturn().getResponse().getHeader(HttpHeaders.ETAG);

		MvcResult regeneratedResult = mockMvc.perform(withCsrf(
				post("/api/imports/users/previews/{previewId}/revalidations", original.id())
						.session(session)
						.with(localLogin(administrator.getId()))
						.header(HttpHeaders.IF_MATCH, currentEtag)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview.stale").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(true))
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").value(1))
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").value(1))
				.andExpect(jsonPath("$.preview.mappings.fullNameTemplate").value("{Name}"))
				.andExpect(jsonPath("$.preview.rows[0].values.email").value("regenerated@example.com"))
				.andReturn();
		Preview regenerated = preview(regeneratedResult);
		assertThat(regenerated.id()).isNotEqualTo(original.id());

		MvcResult confirmation = confirm(session, regenerated, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(confirmation, regenerated.id(), 1, 0, 0, 0, 2);
	}

	@Test
	void staleInvalidPreviewRegeneratesFromRetainedStateButRemainsUnconfirmable() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult originalResult = createPreviewResult(session, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Invalid User,not-an-email,Current Role,api-admin@example.com,Current Team,,false
				""", "ERROR")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andReturn();
		Preview original = preview(originalResult);
		teamService.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Intervening Team", "#abcdef");
		String currentEtag = getPreview(session, original.id())
				.andExpect(status().isOk())
				.andReturn().getResponse().getHeader(HttpHeaders.ETAG);

		MvcResult regeneratedResult = mockMvc.perform(withCsrf(
				post("/api/imports/users/previews/{previewId}/revalidations", original.id())
						.session(session)
						.with(localLogin(administrator.getId()))
						.header(HttpHeaders.IF_MATCH, currentEtag)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(false))
				.andExpect(jsonPath("$.preview.stale").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").value(1))
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").value(1))
				.andExpect(jsonPath("$.preview.mappings.fullNameTemplate").value("{Name}"))
				.andExpect(jsonPath("$.preview.rows[0].action").value("INVALID"))
				.andExpect(jsonPath("$.preview.rows[0].errorCodes[0]").value("INVALID_EMAIL"))
				.andReturn();
		Preview regenerated = preview(regeneratedResult);
		assertThat(regenerated.id()).isNotEqualTo(original.id());

		mockMvc.perform(confirmationRequest(session, regenerated, FIRST_KEY))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_CONFIRMABLE"));
		assertThat(receipts()).isEmpty();
	}

	@Test
	void currentDraftAndReplacedPreviewIdsBothLookMissingAtConfirmation() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview replaced = createPreview(
				session, changingCsv("Replaced User", "replaced@example.com"), "ERROR");
		MvcResult draft = createDraft(session);
		UUID draftId = UUID.fromString(jsonMapper.readTree(draft.getResponse().getContentAsByteArray())
				.get("draft").get("id").stringValue());

		for (UUID unavailableId : List.of(replaced.id(), draftId)) {
			mockMvc.perform(withCsrf(post("/api/imports/users/previews/{previewId}/confirmations", unavailableId)
					.session(session)
					.with(localLogin(administrator.getId()))
					.header(HttpHeaders.IF_MATCH, replaced.etag())
					.header("Idempotency-Key", FIRST_KEY)))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_FOUND"));
		}
		assertThat(receipts()).isEmpty();
	}

	@Test
	void noOpConfirmationPersistsOneReceiptWithoutChangingTheGraphRevisionOrRowVersion() throws Exception {
		existingUser("Stable User", "stable@example.com", administrator.getId(), Set.of(USER));
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Stable User,stable@example.com,Current Role,api-admin@example.com,Current Team,,false
				""", "REPLACE");
		OrganisationSnapshot before = organisationSnapshot();

		MvcResult confirmation = confirm(session, preview, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(confirmation, preview.id(), 0, 0, 0, 0, 0);

		assertThat(organisationSnapshot()).isEqualTo(before);
		assertReceipt(preview, FIRST_KEY, 0, 0, 0, 0, 0);
		MvcResult confirmedPreview = getPreview(session, preview.id())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.confirmed").value(true))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andExpect(jsonPath("$.preview.stale").value(false))
				.andReturn();
		assertPreviewEtag(confirmedPreview, preview.id(), 0, 0, true);
		assertThat(confirmedPreview.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(preview.etag());
	}

	@Test
	void receiptInsertFailureRollsBackTheWholeEndpointTransactionAndLeavesThePreviewConfirmable() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Rollback User,rollback@example.com,Rollback Role,api-admin@example.com,Rollback Team,,false
				""", "ERROR");
		DatabaseSnapshot before = databaseSnapshot();
		installFailingReceiptTrigger();

		mockMvc.perform(confirmationRequest(session, preview, FIRST_KEY))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.status").value(500))
				.andExpect(jsonPath("$.code").value("IMPORT_CONFIRMATION_FAILED"))
				.andExpect(jsonPath("$.message").value("User import confirmation failed"))
				.andExpect(jsonPath("$.path")
						.value("/api/imports/users/previews/{previewId}/confirmations"));

		assertThat(databaseSnapshot()).isEqualTo(before);
		getPreview(session, preview.id())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.confirmed").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(true));
	}

    @Test
    void positionOccupancyConstraintRaceIsSanitizedAndRollsBackEveryAggregate() throws Exception {
        MockHttpSession session = new MockHttpSession();
        Preview preview = createPreview(session, changingCsv("Racing User", "race@example.com"), "ERROR");
        DatabaseSnapshot before = databaseSnapshot();
        List<java.util.Map<String, Object>> positionsBefore = jdbcTemplate.queryForList("SELECT * FROM org_position ORDER BY id");
        jdbcTemplate.execute("CREATE FUNCTION test_csv_occupancy_race() RETURNS trigger AS $$ BEGIN NEW.position_id := '" + administrator.getPositionId() + "'::uuid; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbcTemplate.execute("CREATE TRIGGER test_csv_occupancy_race BEFORE INSERT ON app_user FOR EACH ROW EXECUTE FUNCTION test_csv_occupancy_race()");
        try {
            confirm(session, preview, FIRST_KEY).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("IMPORT_CONFIRMATION_FAILED"))
                    .andExpect(jsonPath("$.message").value("User import confirmation failed"));
            assertThat(databaseSnapshot()).isEqualTo(before);
            assertThat(jdbcTemplate.queryForList("SELECT * FROM org_position ORDER BY id")).isEqualTo(positionsBefore);
            getPreview(session, preview.id()).andExpect(status().isOk()).andExpect(jsonPath("$.preview.confirmable").value(true));
        } finally {
            jdbcTemplate.execute("DROP TRIGGER test_csv_occupancy_race ON app_user");
            jdbcTemplate.execute("DROP FUNCTION test_csv_occupancy_race()");
        }
    }

    @Test
    void replacingProvisionedUserCreatesOnePositionAndReplayKeepsOriginalCounts() throws Exception {
        User provisioned = userRepository.saveAndFlush(User.provision("Provisioned", EmailAddress.of("provisioned@example.com"), Set.of(USER)));
        MockHttpSession session = new MockHttpSession();
        Preview preview = createPreview(session, """
                Name,Email,Job,Manager,Team,Supplier,Admin
                Provisioned,provisioned@example.com,Current Role,api-admin@example.com,Current Team,,false
                """, "REPLACE");
        long positionCount = positionRepository.count();
        MvcResult first = confirm(session, preview, FIRST_KEY).andExpect(status().isOk()).andReturn();
        assertConfirmationBody(first, preview.id(), 0, 1, 0, 0, 1);
        User assigned = userRepository.findById(provisioned.getId()).orElseThrow();
        assertThat(assigned.getPositionId().version()).isEqualTo(7);
        assertThat(positionRepository.count()).isEqualTo(positionCount + 1);
        assertThat(positionRepository.findById(assigned.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(administrator.getPositionId());
        MvcResult replay = confirm(session, preview, FIRST_KEY).andExpect(status().isOk()).andReturn();
        assertConfirmationBody(replay, preview.id(), 0, 1, 0, 0, 1);
        assertThat(positionRepository.count()).isEqualTo(positionCount + 1);
    }

    @Test
    void structuralOnlyReplacementPreservesOccupiedAndVacantReportsAndCountsOneUpdate() throws Exception {
        User manager = existingUser("Manager", "manager@example.com", administrator.getId(), Set.of(USER));
        User report = existingUser("Report", "report@example.com", manager.getId(), Set.of(USER));
        com.jm.simpleorgchart.position.Position vacancy = positionRepository.saveAndFlush(com.jm.simpleorgchart.position.Position.create(manager.getPositionId(), currentTeam.getId(), currentRole));
        long personVersion = jdbcTemplate.queryForObject("SELECT row_version FROM app_user WHERE id = ?", Long.class, manager.getId());
        MockHttpSession session = new MockHttpSession();
        Preview preview = createPreview(session, """
                Name,Email,Job,Manager,Team,Supplier,Admin
                Manager,manager@example.com,New Role,api-admin@example.com,Current Team,,false
                """, "REPLACE");
        MvcResult result = confirm(session, preview, FIRST_KEY).andExpect(status().isOk()).andReturn();
        assertConfirmationBody(result, preview.id(), 0, 1, 1, 0, 1);
        assertThat(userRepository.findById(manager.getId()).orElseThrow().getPositionId()).isEqualTo(manager.getPositionId());
        assertThat(positionRepository.findById(report.getPositionId()).orElseThrow().getManagerPositionId()).isEqualTo(manager.getPositionId());
        assertThat(positionRepository.findById(vacancy.getId()).orElseThrow().getManagerPositionId()).isEqualTo(manager.getPositionId());
        assertThat(jdbcTemplate.queryForObject("SELECT row_version FROM app_user WHERE id = ?", Long.class, manager.getId())).isEqualTo(personVersion);
    }

	@Test
	void organisationMutationAfterPreviewReturns412WithoutImportWritesOrReceipt() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(session, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Stale User,stale-user@example.com,Current Role,api-admin@example.com,Current Team,,false
				""", "ERROR");
		teamService.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Intervening Team", "#abcdef");
		DatabaseSnapshot afterMutation = databaseSnapshot();

		mockMvc.perform(confirmationRequest(session, preview, FIRST_KEY))
				.andExpect(status().isPreconditionFailed())
				.andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));

		assertThat(databaseSnapshot()).isEqualTo(afterMutation);
		assertThat(receipts()).isEmpty();
		MvcResult stale = getPreview(session, preview.id())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.stale").value(true))
				.andExpect(jsonPath("$.preview.confirmed").value(false))
				.andReturn();
		assertPreviewEtag(stale, preview.id(), 0, 1, false);
	}

	@Test
	void firstChangingPreviewInvalidatesASecondPreviewCapturedAtTheSameRevision() throws Exception {
		MockHttpSession firstSession = new MockHttpSession();
		MockHttpSession secondSession = new MockHttpSession();
		Preview first = createPreview(firstSession, changingCsv("First Import", "first-import@example.com"), "ERROR");
		Preview second = createPreview(secondSession, changingCsv("Second Import", "second-import@example.com"), "ERROR");
		assertThat(first.body().get("capturedOrganisationRevision").longValue()).isZero();
		assertThat(second.body().get("capturedOrganisationRevision").longValue()).isZero();

		MvcResult firstConfirmation = confirm(firstSession, first, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(firstConfirmation, first.id(), 1, 0, 0, 0, 1);
		mockMvc.perform(confirmationRequest(secondSession, second, SECOND_KEY))
				.andExpect(status().isPreconditionFailed())
				.andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));

		assertThat(userGraph()).containsExactly(
				new UserGraphRow("API Administrator", "api-admin@example.com", null,
						"Current Team", "Current Role", null, "COMPLETE", "ADMIN,USER"),
				new UserGraphRow("First Import", "first-import@example.com", "api-admin@example.com",
						"Current Team", "Current Role", null, "PROFILE_PENDING", "USER"));
		assertThat(committedRevision()).isEqualTo(1);
		assertThat(receipts()).hasSize(1);
	}

	@Test
	void noOpSuccessLeavesADistinctSameRevisionPreviewConfirmable() throws Exception {
		existingUser("Stable User", "stable@example.com", administrator.getId(), Set.of(USER));
		MockHttpSession noOpSession = new MockHttpSession();
		MockHttpSession changingSession = new MockHttpSession();
		Preview noOp = createPreview(noOpSession, """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Stable User,stable@example.com,Current Role,api-admin@example.com,Current Team,,false
				""", "REPLACE");
		Preview changing = createPreview(
				changingSession, changingCsv("After No-op", "after-noop@example.com"), "ERROR");

		MvcResult noOpConfirmation = confirm(noOpSession, noOp, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(noOpConfirmation, noOp.id(), 0, 0, 0, 0, 0);
		MvcResult stillCurrent = getPreview(changingSession, changing.id())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.stale").value(false))
				.andExpect(jsonPath("$.preview.confirmed").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(true))
				.andReturn();
		assertPreviewEtag(stillCurrent, changing.id(), 0, 0, false);
		assertThat(stillCurrent.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(changing.etag());

		MvcResult changingConfirmation = confirm(changingSession, changing, SECOND_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(changingConfirmation, changing.id(), 1, 0, 0, 0, 1);
		assertThat(committedRevision()).isEqualTo(1);
		assertThat(receipts()).hasSize(2);
		assertThat(userGraph()).extracting(UserGraphRow::email)
				.containsExactly("after-noop@example.com", "api-admin@example.com", "stable@example.com");
	}

	@Test
	void sameKeyReplaysAfterThePreviewIsReplacedAndAfterTheSessionIsLost() throws Exception {
		MockHttpSession originalSession = new MockHttpSession();
		Preview preview = createPreview(
				originalSession, changingCsv("Session Replay", "session-replay@example.com"), "ERROR");
		MvcResult initial = confirm(originalSession, preview, FIRST_KEY)
				.andExpect(status().isOk())
				.andReturn();
		assertConfirmationBody(initial, preview.id(), 1, 0, 0, 0, 1);
		createDraft(originalSession);
		DatabaseSnapshot beforeReplay = databaseSnapshot();

		MvcResult replacedPreviewReplay = mockMvc.perform(
				confirmationRequest(originalSession, preview, FIRST_KEY))
				.andExpect(status().isOk())
				.andReturn();
		MvcResult lostSessionReplay = mockMvc.perform(
				confirmationRequest(new MockHttpSession(), preview, FIRST_KEY))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(replacedPreviewReplay.getResponse().getContentAsString())
				.isEqualTo(initial.getResponse().getContentAsString());
		assertThat(lostSessionReplay.getResponse().getContentAsString())
				.isEqualTo(initial.getResponse().getContentAsString());
		assertThat(databaseSnapshot()).isEqualTo(beforeReplay);
		assertThat(receipts()).hasSize(1);
	}

	@Test
	void aDifferentKeyCannotReconfirmTheConfirmedCurrentPreview() throws Exception {
		MockHttpSession session = new MockHttpSession();
		Preview preview = createPreview(
				session, changingCsv("Single Confirmation", "single-confirmation@example.com"), "ERROR");
		confirm(session, preview, FIRST_KEY).andExpect(status().isOk());
		DatabaseSnapshot afterConfirmation = databaseSnapshot();

		mockMvc.perform(confirmationRequest(session, preview, SECOND_KEY))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_CONFIRMABLE"));

		assertThat(databaseSnapshot()).isEqualTo(afterConfirmation);
		assertThat(receipts()).hasSize(1);
	}

	private User existingUser(String name, String email, UUID managerId, Set<com.jm.simpleorgchart.user.UserRole> roles) {
		User user = ImportTestFixtures.createUser(positionRepository, name, EmailAddress.of(email), managerId, currentTeam.getId(), currentRole, roles);
		user.completeProfile();
		return userRepository.saveAndFlush(user);
	}

	private Preview createPreview(MockHttpSession session, String csv, String strategy) throws Exception {
		MvcResult result = createPreviewResult(session, csv, strategy)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview.confirmed").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(true))
				.andReturn();
		return preview(result);
	}

	private org.springframework.test.web.servlet.ResultActions createPreviewResult(
			MockHttpSession session,
			String csv,
			String strategy) throws Exception {
		MvcResult draft = mockMvc.perform(withCsrf(multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", "users.csv", "text/csv",
						csv.getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session)
				.with(localLogin(administrator.getId()))))
				.andExpect(status().isCreated())
				.andReturn();
		String location = draft.getResponse().getHeader(HttpHeaders.LOCATION);
		ObjectNode draftSettings = (ObjectNode) jsonMapper.readTree(settings(strategy));
		draftSettings.remove("firstRow");
		MvcResult saved = mockMvc.perform(withCsrf(put(location)
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, draft.getResponse().getHeader(HttpHeaders.ETAG))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsBytes(draftSettings))))
				.andExpect(status().isOk())
				.andReturn();
		return mockMvc.perform(withCsrf(post(location + "/previews")
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, saved.getResponse().getHeader(HttpHeaders.ETAG))));
	}

	private Preview preview(MvcResult result) throws Exception {
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		UUID id = UUID.fromString(body.get("id").stringValue());
		long capturedRevision = body.get("capturedOrganisationRevision").longValue();
		long currentRevision = body.get("currentOrganisationRevision").longValue();
		String etag = result.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(etag).isEqualTo(expectedPreviewEtag(id, capturedRevision, currentRevision, false));
		assertThat(body.has("etag")).isFalse();
		return new Preview(id, etag, body);
	}

	private MvcResult createDraft(MockHttpSession session) throws Exception {
		return mockMvc.perform(withCsrf(multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", "replacement.csv", "text/csv",
						"Name,Email\nReplacement,replacement@example.com\n"
								.getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session)
				.with(localLogin(administrator.getId()))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("ERROR"))
				.andReturn();
	}

	private org.springframework.test.web.servlet.ResultActions confirm(
			MockHttpSession session,
			Preview preview,
			String key) throws Exception {
		return mockMvc.perform(confirmationRequest(session, preview, key));
	}

	private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder confirmationRequest(
			MockHttpSession session,
			Preview preview,
			String key) throws Exception {
		return withCsrf(post("/api/imports/users/previews/{previewId}/confirmations", preview.id())
				.session(session)
				.with(localLogin(administrator.getId()))
				.header(HttpHeaders.IF_MATCH, preview.etag())
				.header("Idempotency-Key", key));
	}

	private org.springframework.test.web.servlet.ResultActions getPreview(MockHttpSession session, UUID previewId)
			throws Exception {
		return mockMvc.perform(get("/api/imports/users/previews/{previewId}", previewId)
				.session(session)
				.with(localLogin(administrator.getId())));
	}

	private <T extends org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<T>> T
			withCsrf(T request) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(
				result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
		request.cookie(cookie);
		request.header(response.headerName(), response.token());
		return request;
	}

	private void assertConfirmationBody(
			MvcResult result,
			UUID previewId,
			int createdUsers,
			int updatedUsers,
			int createdJobRoles,
			int createdTeams,
			long revision) throws Exception {
		ObjectNode expected = jsonMapper.createObjectNode()
				.put("previewId", previewId.toString())
				.put("organisationRevision", revision);
		expected.putObject("summary")
				.put("createdUsers", createdUsers)
				.put("updatedUsers", updatedUsers)
				.put("createdJobRoles", createdJobRoles)
				.put("createdTeams", createdTeams);
		assertThat(result.getResponse().getContentAsString())
				.isEqualTo(jsonMapper.writeValueAsString(expected));
	}

	private void assertPreviewEtag(
			MvcResult result,
			UUID previewId,
			long capturedRevision,
			long currentRevision,
			boolean confirmed) throws Exception {
		String expected = expectedPreviewEtag(previewId, capturedRevision, currentRevision, confirmed);
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(expected);
		assertThat(body.has("etag")).isFalse();
	}

	private void assertReceipt(
			Preview preview,
			String key,
			int createdUsers,
			int updatedUsers,
			int createdJobRoles,
			int createdTeams,
			long revision) {
		assertThat(receipts()).containsExactly(new ReceiptRow(
				administrator.getId(),
				UUID.fromString(key),
				expectedFingerprint(preview.id(), preview.etag()),
				preview.id(),
				createdUsers,
				updatedUsers,
				createdJobRoles,
				createdTeams,
				revision,
				RECEIPT_TIME));
	}

	private List<UserGraphRow> userGraph() {
		return jdbcTemplate.query("""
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
				resultSet.getString("roles")));
	}

	private List<TeamRow> teams() {
		return jdbcTemplate.query("SELECT name, colour FROM team ORDER BY name",
				(resultSet, row) -> new TeamRow(resultSet.getString("name"), resultSet.getString("colour")));
	}

	private List<String> jobRoles() {
		return jdbcTemplate.queryForList("SELECT name FROM job_role ORDER BY name", String.class);
	}

	private List<ReceiptRow> receipts() {
		return jdbcTemplate.query("""
				SELECT actor_id, idempotency_key, encode(request_fingerprint, 'hex') AS fingerprint,
				       preview_id, created_users, updated_users, created_job_roles, created_teams,
				       organisation_revision, created_at
				FROM user_import_confirmation_receipt
				ORDER BY actor_id, idempotency_key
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
	}

	private OrganisationSnapshot organisationSnapshot() {
		return new OrganisationSnapshot(committedRevision(), userRows(), roleRows(), teamRows(), jobRoleRows());
	}

	private DatabaseSnapshot databaseSnapshot() {
		OrganisationSnapshot organisation = organisationSnapshot();
		return new DatabaseSnapshot(
				organisation.revision(),
				organisation.users(),
				organisation.roles(),
				organisation.teams(),
				organisation.jobRoles(),
				receipts());
	}

	private List<DatabaseUser> userRows() {
		return jdbcTemplate.query("""
				SELECT u.id, full_name, email, position.manager_position_id AS manager_id, position.team_id, position.job_role_id,
				       supplier_name, onboarding_state, u.row_version
				FROM app_user u LEFT JOIN org_position position ON position.id = u.position_id ORDER BY u.id
				""", (resultSet, row) -> new DatabaseUser(
				resultSet.getObject("id", UUID.class),
				resultSet.getString("full_name"),
				resultSet.getString("email"),
				resultSet.getObject("manager_id", UUID.class),
				resultSet.getObject("team_id", UUID.class),
				resultSet.getObject("job_role_id", UUID.class),
				resultSet.getString("supplier_name"),
				resultSet.getString("onboarding_state"),
				resultSet.getLong("row_version")));
	}

	private List<DatabaseUserRole> roleRows() {
		return jdbcTemplate.query("SELECT user_id, role FROM app_user_role ORDER BY user_id, role",
				(resultSet, row) -> new DatabaseUserRole(
						resultSet.getObject("user_id", UUID.class), resultSet.getString("role")));
	}

	private List<DatabaseTeam> teamRows() {
		return jdbcTemplate.query("SELECT id, name, colour FROM team ORDER BY id",
				(resultSet, row) -> new DatabaseTeam(
						resultSet.getObject("id", UUID.class),
						resultSet.getString("name"),
						resultSet.getString("colour")));
	}

	private List<DatabaseJobRole> jobRoleRows() {
		return jdbcTemplate.query("SELECT id, name FROM job_role ORDER BY id",
				(resultSet, row) -> new DatabaseJobRole(
						resultSet.getObject("id", UUID.class), resultSet.getString("name")));
	}

	private long committedRevision() {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private void installFailingReceiptTrigger() {
		jdbcTemplate.execute("""
				CREATE OR REPLACE FUNCTION test_fail_confirmation_receipt()
				RETURNS trigger AS $$
				BEGIN
				  RAISE EXCEPTION 'test confirmation receipt failure';
				END;
				$$ LANGUAGE plpgsql
				""");
		jdbcTemplate.execute("""
				CREATE TRIGGER test_fail_confirmation_receipt
				BEFORE INSERT ON user_import_confirmation_receipt
				FOR EACH ROW EXECUTE FUNCTION test_fail_confirmation_receipt()
				""");
	}

	private static String changingCsv(String name, String email) {
		return "Name,Email,Job,Manager,Team,Supplier,Admin\n"
				+ name + "," + email + ",Current Role,api-admin@example.com,Current Team,,false\n";
	}

	private static String settings(String strategy) {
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
				  "existingEmailStrategy": "%s"
				}
				""".formatted(strategy);
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-30T10:00:00Z");
		OidcIdToken token = new OidcIdToken("confirmation-api-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		LocalOidcUser principal = new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token));
		return oidcLogin().oidcUser(principal);
	}

	private static String expectedPreviewEtag(
			UUID previewId,
			Long capturedRevision,
			Long currentRevision,
			boolean confirmed) {
		MessageDigest digest = sha256();
		digest.update((byte) 1);
		digest.update(ByteBuffer.allocate(16)
				.putLong(previewId.getMostSignificantBits())
				.putLong(previewId.getLeastSignificantBits())
				.array());
		updateRevision(digest, capturedRevision);
		updateRevision(digest, currentRevision);
		digest.update(confirmed ? (byte) 1 : (byte) 0);
		return '"' + Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest()) + '"';
	}

	private static void updateRevision(MessageDigest digest, Long revision) {
		if (revision == null) {
			digest.update((byte) 0);
			return;
		}
		digest.update((byte) 1);
		digest.update(ByteBuffer.allocate(Long.BYTES).putLong(revision).array());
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

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock confirmationClock() {
			return Clock.fixed(RECEIPT_TIME, ZoneOffset.UTC);
		}
	}

	private record Preview(UUID id, String etag, JsonNode body) {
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

	private record OrganisationSnapshot(
			long revision,
			List<DatabaseUser> users,
			List<DatabaseUserRole> roles,
			List<DatabaseTeam> teams,
			List<DatabaseJobRole> jobRoles) {
	}

	private record DatabaseSnapshot(
			long revision,
			List<DatabaseUser> users,
			List<DatabaseUserRole> roles,
			List<DatabaseTeam> teams,
			List<DatabaseJobRole> jobRoles,
			List<ReceiptRow> receipts) {
	}

	private record DatabaseUser(
			UUID id,
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			String supplierName,
			String onboardingState,
			long rowVersion) {
	}

	private record DatabaseUserRole(UUID userId, String role) {
	}

	private record DatabaseTeam(UUID id, String name, String colour) {
	}

	private record DatabaseJobRole(UUID id, String name) {
	}
}

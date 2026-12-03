package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationImportDraftApiComponentTests.login;
import static com.jm.simpleorgchart.orgimport.OrganisationImportPreviewApiComponentTests.plainHeaderCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jm.simpleorgchart.team.TeamService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Exercises the public workflow with real security, services, session transitions and PostgreSQL. */
@AutoConfigureMockMvc
class OrganisationImportJourneyTests extends OrganisationConfirmationTestSupport {

	@Autowired MockMvc mvc;
	@Autowired JsonMapper mapper;
	@Autowired TeamService teamService;

	@Test
	void administratorRoundTripsExportThenMergesReviewedChangesAndReplaysDurableReceipts() throws Exception {
		var session = new MockHttpSession();
		var before = database();
		var exported = mvc.perform(get("/api/organisation-export").session(session).with(login(admin)))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/json;charset=UTF-8"))
				.andExpect(header().string("Cache-Control", "no-store")).andReturn();
		assertThat(exported.getResponse().getHeader("Content-Disposition"))
				.matches("attachment; filename=\"simple-org-chart-\\d{4}-\\d{2}-\\d{2}T\\d{6}Z\\.json\"");
		String json = exported.getResponse().getContentAsString();
		assertThat(json).endsWith("\n").doesNotContain("private-subject", "https://identity.example",
				admin.getId().toString(), replacement.getId().toString(), "onboardingState", "organisationRevision");
		assertThat(database()).isEqualTo(before);

		var noOp = preview(upload(exported.getResponse().getContentAsByteArray(), session), session);
		assertSummary(noOp, """
				{"declaredPeople":3,"declaredTeams":1,"declaredJobRoles":1,
				 "createdPeople":0,"replacedPeople":0,"noChangePeople":3,"skippedPeople":0,"invalidPeople":0,
				 "newTeams":0,"recolouredTeams":0,"reusedTeams":1,"newJobRoles":0,"reusedJobRoles":1,
				 "proposedAdministratorCount":1,"declaredPositions":3,"createdPositions":0,"updatedPositions":0,"noChangePositions":3,"invalidPositions":0,"occupancyChanges":0,"vacantPositions":0}
				""");
		assertThat(body(noOp).get("people")).allSatisfy(row ->
				assertThat(row.get("action").asText()).isEqualTo("NO_CHANGES"));
		UUID noOpKey = UUID.randomUUID();
		var noOpReceipt = confirm(noOp, session, noOpKey);
		assertReceipt(noOpReceipt, noOp, 0, 0, 0, 0, 0, 0);
		// Compare all persisted organisation rows, including versions and identity links, excluding only receipts.
		assertThat(database().subList(0, 7)).isEqualTo(before.subList(0, 7));
		assertThat(receipts.count()).isEqualTo(1);
		assertReplay(noOp, noOpKey, noOpReceipt);

		String changedJson = """
{
  "orgVersion": 1,
  "teams": [
	{
	  "name": " existing ",
	  "colour": "#445566"
	},
	{
	  "name": "New team",
	  "colour": "#AABBCC"
	}
  ],
  "jobRoles": [
	{
	  "name": "New role"
	}
  ],
  "people": [
	{
	  "fullName": "After",
	  "email": " REPLACE@EXAMPLE.COM ",
	  "supplierName": null,
	  "administrator": true
	},
	{
	  "fullName": "Lead",
	  "email": "lead@example.com",
	  "supplierName": null,
	  "administrator": false
	}
  ],
  "positions": [
	{
	  "id": "38225254-1b57-3947-b13d-fb364a802c8e",
	  "jobRole": "New role",
	  "team": "New team",
	  "managerPositionId": "30ad2c0f-2371-3693-b75d-bfc09a93f3e5",
	  "occupantEmail": " REPLACE@EXAMPLE.COM "
	},
	{
	  "id": "30ad2c0f-2371-3693-b75d-bfc09a93f3e5",
	  "jobRole": "New role",
	  "team": "New team",
	  "managerPositionId": "e64c7d89-f26b-3197-aefa-854d13d7dd61",
	  "occupantEmail": "lead@example.com"
	}
  ]
}
""";
		var draft = upload(changedJson.getBytes(java.nio.charset.StandardCharsets.UTF_8), session);
		assertThat(body(draft).get("resolutionsComplete").asBoolean()).isFalse();
		assertThat(body(draft).get("teamColourConflicts")).isEqualTo(mapper.readTree("""
				[{"teamName":"Existing","currentColour":"#112233","importedColour":"#445566"}]
				"""));
		var resolved = mvc.perform(put(location(draft)).session(session).with(login(admin)).with(csrf())
				.header("If-Match", etag(draft)).contentType(MediaType.APPLICATION_JSON).content("""
				{"existingEmailStrategy":"REPLACE","teamColourDecisions":[
				 {"teamName":"Existing","currentColour":"#112233","importedColour":"#445566","resolution":"USE_IMPORTED"}]}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.draft.resolutionsComplete").value(true)).andReturn();
		var changes = mvc.perform(post(location(draft) + "/previews").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(resolved)))
				.andExpect(status().isCreated()).andReturn();
		assertSummary(changes, """
				{"declaredPeople":2,"declaredTeams":2,"declaredJobRoles":1,
				 "createdPeople":1,"replacedPeople":1,"noChangePeople":0,"skippedPeople":0,"invalidPeople":0,
				 "newTeams":1,"recolouredTeams":1,"reusedTeams":0,"newJobRoles":1,"reusedJobRoles":0,
				 "proposedAdministratorCount":2,"declaredPositions":2,"createdPositions":1,"updatedPositions":1,"noChangePositions":0,"invalidPositions":0,"occupancyChanges":1,"vacantPositions":0}
				""");
		assertThat(body(changes).at("/people/0/action").asText()).isEqualTo("REPLACE");
		assertThat(body(changes).at("/people/0/overwriteFields")).isEqualTo(mapper.readTree(
				"[\"FULL_NAME\",\"SUPPLIER\",\"ADMINISTRATOR\"]"));
		assertThat(body(changes).at("/people/1/action").asText()).isEqualTo("CREATE");
		assertThat(body(changes).at("/catalogues/recolouredTeams/0/currentColour").asText()).isEqualTo("#112233");
		assertThat(body(changes).at("/catalogues/recolouredTeams/0/colour").asText()).isEqualTo("#445566");
		assertThat(database().subList(0, 7)).isEqualTo(before.subList(0, 7));

		var returned = mvc.perform(post(location(changes) + "/drafts").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(changes)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("draft"))
				.andExpect(jsonPath("$.draft.etag").doesNotExist()).andReturn();
		changes = mvc.perform(post(location(returned) + "/previews").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(returned)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("preview"))
				.andExpect(jsonPath("$.preview.etag").doesNotExist()).andReturn();

		UUID changeKey = UUID.randomUUID();
		var receipt = confirm(changes, session, changeKey);
		assertReceipt(receipt, changes, 1, 1, 1, 1, 1, 1);
		assertThat(revision()).isEqualTo(1);
		assertThat(receipts.count()).isEqualTo(2);
		assertThat(users.count()).isEqualTo(4);
		assertThat(teams.count()).isEqualTo(2);
		assertThat(roles.count()).isEqualTo(2);
		assertThat(database().get(6)).isEqualTo(before.get(6)); // Exact identity rows remain intact.
		assertThat(teams.findById(team.getId()).orElseThrow().getColour()).isEqualTo("#445566");
		var lead = required("lead@example.com");
		var after = required("replace@example.com");
		assertThat(after.getId()).isEqualTo(replacement.getId());
		assertThat(after.getFullName()).isEqualTo("After");
		assertThat(position(after).getManagerPositionId()).isEqualTo(lead.getPositionId());
		assertThat(after.getSupplierName()).isNull();
		assertThat(after.getRoles()).containsExactlyInAnyOrder(com.jm.simpleorgchart.user.UserRole.USER,
				com.jm.simpleorgchart.user.UserRole.ADMIN);
		assertThat(after.isProfileComplete()).isTrue();
		assertThat(position(lead).getManagerPositionId()).isEqualTo(admin.getPositionId());
		assertThat(lead.isProfileComplete()).isFalse();
		assertThat(position(after).getTeamId()).isEqualTo(position(lead).getTeamId());
		assertThat(teams.findById(position(lead).getTeamId()).orElseThrow().getColour()).isEqualTo("#aabbcc");
		assertThat(position(after).getJobRole().getId()).isEqualTo(position(lead).getJobRole().getId()).isNotEqualTo(role.getId());
		assertThat(required("omitted@example.com").getFullName()).isEqualTo("Omitted");
		assertThat(position(required("omitted@example.com")).getManagerPositionId()).isEqualTo(admin.getPositionId());
		mvc.perform(get(location(changes)).session(session).with(login(admin)))
				.andExpect(jsonPath("$.preview.confirmed").value(true)).andExpect(jsonPath("$.preview.confirmable").value(false));
		assertReplay(changes, changeKey, receipt);
		// The older no-op receipt still returns revision zero after the later import and total session loss.
		assertReplay(noOp, noOpKey, noOpReceipt);
		var finalExport = mvc.perform(get("/api/organisation-export").with(login(admin)))
				.andExpect(status().isOk()).andReturn();
		assertThat(body(finalExport).get("people")).hasSize(4);
		assertThat(body(finalExport).at("/people/1/email").asText()).isEqualTo("lead@example.com");
		assertThat(body(finalExport).get("positions")).anySatisfy(position -> {
			assertThat(position.get("id").asText()).isEqualTo(replacement.getPositionId().toString());
			assertThat(position.get("managerPositionId").asText()).isEqualTo(lead.getPositionId().toString());
		});
	}

	@Test
	void omittedNullablePropertiesRemainInvalidThroughReviewAndRegeneration() throws Exception {
		var session = new MockHttpSession();
		var draft = upload("""
{
  "orgVersion": 1,
  "teams": [],
  "jobRoles": [],
  "people": [
	{
	  "fullName": "After",
	  "email": "replace@example.com",
	  "administrator": false
	}
  ],
  "positions": [
	{
	  "id": "38225254-1b57-3947-b13d-fb364a802c8e",
	  "jobRole": "Engineer",
	  "team": null,
	  "managerPositionId": null,
	  "occupantEmail": "replace@example.com"
	}
  ]
}
""".getBytes(java.nio.charset.StandardCharsets.UTF_8), session);
		assertMissingProperties(body(draft).get("issues"));
		var invalid = preview(draft, session);
		assertMissingProperties(body(invalid).get("issues"));
		assertThat(body(invalid).get("confirmable").asBoolean()).isFalse();
		teamService.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Intervening team", "#abcdef");
		var stale = mvc.perform(get(location(invalid)).session(session).with(login(admin)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.preview.stale").value(true)).andReturn();
		var beforeConfirmation = database();
		var regenerated = mvc.perform(post(location(invalid) + "/revalidations").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(stale)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("preview")).andReturn();
		assertMissingProperties(body(regenerated).get("issues"));
		assertThat(body(regenerated).get("valid").asBoolean()).isFalse();
		mvc.perform(post(location(regenerated) + "/confirmations").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(regenerated)).header("Idempotency-Key", UUID.randomUUID()))
				.andExpect(status().isConflict());
		assertThat(database()).isEqualTo(beforeConfirmation);
	}

	private void assertMissingProperties(JsonNode issues) throws Exception {
		assertThat(issues).isEqualTo(mapper.readTree("""
				[{"code":"REQUIRED_VALUE","location":"/people/0/supplierName","message":"Organisation JSON contains a missing required value"}]
				"""));
	}

	private MvcResult upload(byte[] json, MockHttpSession session) throws Exception {
		return mvc.perform(multipart("/api/imports/organisation/drafts")
				.file(new MockMultipartFile("file", "organisation.json", "application/json", json))
				.file(new MockMultipartFile("settings", "", "application/json", "{\"existingEmailStrategy\":\"REPLACE\"}".getBytes()))
				.session(session).with(login(admin)).with(csrf())).andExpect(status().isCreated())
				.andExpect(jsonPath("$.kind").value("draft"))
				.andExpect(jsonPath("$.draft.etag").doesNotExist()).andReturn();
	}

	private MvcResult preview(MvcResult draft, MockHttpSession session) throws Exception {
		return mvc.perform(post(location(draft) + "/previews").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(draft))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.kind").value("preview"))
				.andExpect(jsonPath("$.preview.etag").doesNotExist()).andReturn();
	}

	private MvcResult confirm(MvcResult preview, MockHttpSession session, UUID requestKey) throws Exception {
		return mvc.perform(post(location(preview) + "/confirmations").session(session).with(login(admin))
				.with(plainHeaderCsrf()).header("If-Match", etag(preview)).header("Idempotency-Key", requestKey))
				.andExpect(status().isOk()).andReturn();
	}

	private void assertSummary(MvcResult preview, String expected) throws Exception {
		assertThat(body(preview).get("valid").asBoolean()).isTrue();
		assertThat(body(preview).get("confirmable").asBoolean()).isTrue();
		assertThat(body(preview).get("issues")).isEmpty();
		assertThat(body(preview).get("summary")).isEqualTo(mapper.readTree(expected));
	}

	private void assertReceipt(MvcResult receipt, MvcResult preview, int people, int updated, int teams,
			int recoloured, int roles, int revision) throws Exception {
		assertThat(body(receipt)).isEqualTo(mapper.readTree("""
				{"previewId":"%s","organisationRevision":%d,"summary":{"createdPeople":%d,"updatedPeople":%d,"createdTeams":%d,
				 "recolouredTeams":%d,"createdJobRoles":%d,"createdPositions":%d,"updatedPositions":%d,"vacantPositions":0}}
				""".formatted(body(preview).get("id").asText(), revision, people, updated, teams, recoloured, roles, people, updated)));
	}

	private void assertReplay(MvcResult preview, UUID requestKey, MvcResult receipt) throws Exception {
		var beforeReplay = database();
		assertThat(confirm(preview, new MockHttpSession(), requestKey).getResponse().getContentAsString())
				.isEqualTo(receipt.getResponse().getContentAsString());
		assertThat(database()).isEqualTo(beforeReplay);
	}

	private JsonNode body(MvcResult result) throws Exception {
		JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
		if (body.has("draft")) return body.get("draft");
		if (body.has("preview")) return body.get("preview");
		return body;
	}
	private static String location(MvcResult result) { return result.getResponse().getHeader("Location"); }
	private static String etag(MvcResult result) { return result.getResponse().getHeader("ETag"); }
}

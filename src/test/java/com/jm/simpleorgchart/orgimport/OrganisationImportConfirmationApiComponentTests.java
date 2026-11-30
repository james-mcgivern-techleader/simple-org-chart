package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static com.jm.simpleorgchart.orgimport.OrganisationImportDraftApiComponentTests.login;
import static com.jm.simpleorgchart.orgimport.OrganisationImportPreviewApiComponentTests.plainHeaderCsrf;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@AutoConfigureMockMvc
class OrganisationImportConfirmationApiComponentTests extends OrganisationConfirmationTestSupport {
	@Autowired MockMvc mvc;
	@Autowired JsonMapper mapper;
	record Preview(String location,String etag) { }
	Preview upload(MockHttpSession session) throws Exception {
		var document=OrganisationImportFixtures.document(List.of(new OrganisationDocumentV1.TeamEntry("New team","#aabbcc")),List.of(new OrganisationDocumentV1.JobRoleEntry("New role")),List.of(person("New Person","new@example.com")));
		var draft=mvc.perform(multipart("/api/imports/organisation/drafts")
			.file(new MockMultipartFile("file","organisation.json","application/json",mapper.writeValueAsBytes(document)))
			.file(new MockMultipartFile("settings","","application/json","{\"existingEmailStrategy\":\"REPLACE\"}".getBytes()))
			.session(session).with(login(admin)).with(csrf())).andExpect(status().isCreated()).andReturn();
		var preview=mvc.perform(post(draft.getResponse().getHeader("Location")+"/previews").session(session).with(login(admin)).with(plainHeaderCsrf())
			.header("If-Match",draft.getResponse().getHeader("ETag"))).andExpect(status().isCreated()).andReturn();
		return new Preview(preview.getResponse().getHeader("Location"),preview.getResponse().getHeader("ETag"));
	}
	MockHttpServletRequestBuilder confirm(Preview preview,MockHttpSession session) {
		return post(preview.location()+"/confirmations").session(session).with(login(admin)).with(plainHeaderCsrf()).header("If-Match",preview.etag()).header("Idempotency-Key",key.value());
	}
	@Test void confirmationReturnsOnlyContractFieldsAndReplaysWithLostSession() throws Exception {
		var session=new MockHttpSession();var preview=upload(session);
		var initial=mvc.perform(confirm(preview,session)).andExpect(status().isOk()).andExpect(jsonPath("$.summary.createdPeople").value(1))
			.andExpect(jsonPath("$.summary.updatedPeople").value(0)).andExpect(jsonPath("$.summary.createdTeams").value(1)).andExpect(jsonPath("$.summary.recolouredTeams").value(0))
			.andExpect(jsonPath("$.summary.createdPositions").value(1)).andExpect(jsonPath("$.summary.updatedPositions").value(0)).andExpect(jsonPath("$.summary.vacantPositions").value(0))
			.andExpect(jsonPath("$.summary.createdJobRoles").value(1)).andExpect(jsonPath("$.organisationRevision").value(1)).andReturn();
		assertThat(mapper.readTree(initial.getResponse().getContentAsString()).size()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT person_id) FROM directory_person_search_chunk WHERE scope='DIRECTORY' AND document @@ to_tsquery('simple', 'new@example.com:*')", Integer.class)).isEqualTo(1);

		mvc.perform(get(preview.location()).session(session).with(login(admin))).andExpect(jsonPath("$.preview.confirmed").value(true));
		var before=database();
		mvc.perform(confirm(preview,new MockHttpSession())).andExpect(status().isOk()).andExpect(content().string(initial.getResponse().getContentAsString()));
		assertThat(database()).isEqualTo(before);
	}
	@Test void csrfAndAdministratorBoundariesProtectTheConfirmationRoute() throws Exception {
		var session=new MockHttpSession();var preview=upload(session);var before=database();String path=preview.location()+"/confirmations";
		mvc.perform(post(path).with(plainHeaderCsrf())).andExpect(status().isUnauthorized());
		mvc.perform(post(path).with(login(omitted)).with(plainHeaderCsrf())).andExpect(status().isForbidden());
		mvc.perform(post(path).session(session).with(login(admin)).header("If-Match",preview.etag()).header("Idempotency-Key",key.value())).andExpect(status().isForbidden());
		mvc.perform(post(path).session(session).with(login(admin)).with(csrf()).header("If-Match",preview.etag()).header("Idempotency-Key",key.value())).andExpect(status().isForbidden());
		assertThat(database()).isEqualTo(before);
	}
	@Test void staleAndMissingPreviewsHaveFixedPrivateErrors() throws Exception {
		var session=new MockHttpSession();var preview=upload(session);
		jdbc.update("UPDATE application_setup SET organisation_revision=1");var before=database();
		mvc.perform(confirm(preview,session)).andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
		mvc.perform(confirm(preview,new MockHttpSession())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_FOUND"));
		var response=mvc.perform(post("/api/imports/organisation/previews/private@example.com/confirmations").with(login(admin)).with(plainHeaderCsrf()).content("private-body"))
			.andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
		assertThat(response).doesNotContain("private@example.com","private-body");assertThat(database()).isEqualTo(before);
	}
	@Test void receiptFailureRollsBackAndReturnsFixed500WithoutLeakingDatabaseValues() throws Exception {
		var session=new MockHttpSession();var preview=upload(session);var before=database();
		var root=(ch.qos.logback.classic.Logger)org.slf4j.LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
		var logs=new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();logs.start();root.addAppender(logs);
		jdbc.execute("CREATE FUNCTION reject_api_confirmation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'private@example.com #aabbcc private-source'; END $$");
		jdbc.execute("CREATE TRIGGER reject_api_confirmation BEFORE INSERT ON organisation_import_confirmation_receipt FOR EACH ROW EXECUTE FUNCTION reject_api_confirmation()");
		try {
			var response=mvc.perform(confirm(preview,session)).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("IMPORT_CONFIRMATION_FAILED"))
				.andExpect(jsonPath("$.message").value("Organisation import confirmation failed")).andReturn().getResponse().getContentAsString();
			assertThat(response).doesNotContain("private@example.com","#aabbcc","private-source");assertThat(database()).isEqualTo(before);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM directory_person_search", Integer.class)).isZero();
			assertThat(logs.list).allSatisfy(event -> {
				assertThat(event.getFormattedMessage()).doesNotContain("private@example.com","#aabbcc","private-source",key.value().toString(),admin.getId().toString());
				assertThat(event.getThrowableProxy()).isNull();
			});
		} finally {root.detachAppender(logs);logs.stop();jdbc.execute("DROP TRIGGER reject_api_confirmation ON organisation_import_confirmation_receipt");jdbc.execute("DROP FUNCTION reject_api_confirmation()");}
	}
}

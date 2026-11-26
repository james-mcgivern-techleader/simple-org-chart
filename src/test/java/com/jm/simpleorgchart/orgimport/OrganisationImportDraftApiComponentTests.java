package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.*;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.userimport.*;

@SpringBootTest @AutoConfigureMockMvc @ConfiguredApplicationTest
@Sql(statements = {"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationImportDraftApiComponentTests extends PostgresIntegrationTest {
	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	private User admin;
	@BeforeEach void setup() { admin = users.saveAndFlush(User.provision("Admin", EmailAddress.of("admin@example.com"), Set.of(UserRole.USER, UserRole.ADMIN))); }

	@Test void securityErrorsNeverReflectOrganisationImportPathValues() throws Exception {
		String path = "/api/organisation-import-drafts/private@example.com";
		var ordinary = users.saveAndFlush(User.provision("Reader", EmailAddress.of("reader@example.com"), Set.of(UserRole.USER)));
		var anonymous = mvc.perform(get(path)).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.path").value("/api/organisation-import-drafts/{draftId}")).andReturn();
		var forbidden = mvc.perform(get(path).with(login(ordinary))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.path").value("/api/organisation-import-drafts/{draftId}")).andReturn();
		var csrfFailure = mvc.perform(put(path + "/resolutions").with(login(admin)).contentType("application/json")
				.content(OrganisationImportDraftControllerTests.RESOLUTIONS)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.path").value("/api/organisation-import-drafts/{draftId}/resolutions")).andReturn();
		for (var result : List.of(anonymous, forbidden, csrfFailure)) {
			assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com");
		}
	}

	@Test void everyEndpointRequiresLocalAdministrator() throws Exception {
		var ordinary = users.saveAndFlush(User.provision("Reader", EmailAddress.of("reader@example.com"), Set.of(UserRole.USER)));
		for (boolean authenticated : List.of(false, true)) {
			for (AbstractMockHttpServletRequestBuilder<?> request : List.of(upload(), get("/api/organisation-import-workflow"),
					get("/api/organisation-import-drafts/00000000-0000-0000-0000-000000000001"),
					put("/api/organisation-import-drafts/00000000-0000-0000-0000-000000000001/resolutions")
							.contentType("application/json").content(OrganisationImportDraftControllerTests.RESOLUTIONS).header("If-Match", "\"one\""))) {
				request.with(csrf()); if (authenticated) request.with(login(ordinary));
				mvc.perform(request).andExpect(status().is(authenticated ? 403 : 401));
			}
		}
	}

	@Test void csrfAndFatalUploadLeaveUsableDraftUnchangedAndCsvStateIndependent() throws Exception {
		var session = new MockHttpSession();
		var csvResult = mvc.perform(multipart("/api/user-import-drafts")
				.file(new org.springframework.mock.web.MockMultipartFile("file", "file.csv", "text/csv", "Name,Email\nPerson,person@example.com\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
				.file(OrganisationImportDraftControllerTests.settings("{\"firstRow\":\"HEADER\"}"))
				.session(session).with(login(admin)).with(csrf())).andExpect(status().isCreated()).andReturn();
		String csvEtag = csvResult.getResponse().getHeader("ETag");
		var created = mvc.perform(upload().session(session).with(login(admin)).with(csrf())).andExpect(status().isCreated()).andReturn();
		var location = created.getResponse().getHeader("Location"); var etag = created.getResponse().getHeader("ETag");
		mvc.perform(upload().session(session).with(login(admin))).andExpect(status().isForbidden());
		mvc.perform(put(location + "/resolutions").session(session).with(login(admin)).header("If-Match", etag)
				.contentType("application/json").content(OrganisationImportDraftControllerTests.RESOLUTIONS)).andExpect(status().isForbidden());
		mvc.perform(multipart("/api/organisation-import-drafts").file(OrganisationImportDraftControllerTests.file("{"))
				.file(OrganisationImportDraftControllerTests.settings(OrganisationImportDraftControllerTests.SETTINGS))
				.session(session).with(login(admin)).with(csrf())).andExpect(status().isUnprocessableContent());
		mvc.perform(get(location).session(session).with(login(admin))).andExpect(status().isOk()).andExpect(header().string("ETag", etag));
		mvc.perform(get("/api/organisation-import-workflow").session(session).with(login(admin))).andExpect(jsonPath("$.draft.etag").value(etag));
		mvc.perform(get("/api/user-import-workflow").session(session).with(login(admin)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.etag").value(csvEtag));
		mvc.perform(get(location).session(session).with(login(users.saveAndFlush(User.provision("Other", EmailAddress.of("other@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)))))).andExpect(status().isNotFound());
	}

	static MockMultipartHttpServletRequestBuilder upload() {
		return multipart("/api/organisation-import-drafts").file(OrganisationImportDraftControllerTests.file(OrganisationImportDraftControllerTests.JSON))
				.file(OrganisationImportDraftControllerTests.settings(OrganisationImportDraftControllerTests.SETTINGS));
	}
	static RequestPostProcessor login(User user) {
		var now = Instant.parse("2026-11-06T10:00:00Z");
		var token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), token)));
	}
}

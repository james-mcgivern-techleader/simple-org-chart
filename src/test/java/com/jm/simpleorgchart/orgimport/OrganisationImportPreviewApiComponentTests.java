package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.jm.simpleorgchart.orgimport.OrganisationImportDraftApiComponentTests.login;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.*;

@SpringBootTest @AutoConfigureMockMvc @ConfiguredApplicationTest
@Sql(statements = {"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationImportPreviewApiComponentTests extends PostgresIntegrationTest {
 @Autowired MockMvc mvc;
 @Autowired UserRepository users;
 User admin; User ordinary;
 @BeforeEach void setup() {
  admin = users.saveAndFlush(User.provision("Admin", EmailAddress.of("admin@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
  ordinary = users.saveAndFlush(User.provision("Reader", EmailAddress.of("reader@example.com"), Set.of(UserRole.USER)));
 }
 static org.springframework.test.web.servlet.request.RequestPostProcessor plainHeaderCsrf() {
  return request -> {
   csrf().asHeader().postProcessRequest(request);
   var raw = (org.springframework.security.web.csrf.CsrfToken) request.getAttribute("org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors$CsrfRequestPostProcessor$TestCsrfTokenRepository.TOKEN");
   request.removeHeader(raw.getHeaderName()); request.addHeader(raw.getHeaderName(), raw.getToken()); return request;
  };
 }
 @Test void everyPreviewEndpointRequiresAdministratorAndSafeErrors() throws Exception {
  var paths = new ArrayList<>(OrganisationImportPreviewControllerTests.paths()); paths.add("/api/imports/organisation/previews/00000000-0000-0000-0000-000000000001");
  for (var path : paths) {
   String bad = path.replace("00000000-0000-0000-0000-000000000001", "private@example.com");
   boolean read = path.equals(paths.getLast());
   for (boolean authenticated : List.of(false, true)) {
    var request = (read ? get(bad) : post(bad)).with(plainHeaderCsrf()).header("If-Match", "\"one\"");
    if (authenticated) request.with(login(ordinary));
    var result = mvc.perform(request).andExpect(status().is(authenticated ? 403 : 401)).andReturn();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com");
   }
  }
 }
 @Test void csrfRequiresHeaderAndPreservesDraftOnRejection() throws Exception {
  var session = new MockHttpSession();
  var draft = mvc.perform(multipart("/api/imports/organisation/drafts")
    .file(OrganisationImportDraftControllerTests.file(OrganisationImportPreviewControllerTests.EMPTY))
    .file(OrganisationImportDraftControllerTests.settings(OrganisationImportDraftControllerTests.SETTINGS))
    .session(session).with(login(admin)).with(csrf())).andExpect(status().isCreated()).andReturn();
  String location = draft.getResponse().getHeader("Location"); String tag = draft.getResponse().getHeader("ETag");
  for (var path : OrganisationImportPreviewControllerTests.paths()) {
   mvc.perform(post(path).session(session).with(login(admin)).header("If-Match", tag)).andExpect(status().isForbidden());
   mvc.perform(post(path).session(session).with(login(admin)).with(csrf()).header("If-Match", tag)).andExpect(status().isForbidden());
  }
  mvc.perform(get(location).session(session).with(login(admin))).andExpect(status().isOk()).andExpect(header().string("ETag", tag));
  // Header-only CSRF succeeds even for an empty form media type.
  mvc.perform(post(location + "/previews").session(session).with(login(admin)).with(plainHeaderCsrf()).header("If-Match", tag)
    .contentType("application/x-www-form-urlencoded")).andExpect(status().isCreated());
 }
}

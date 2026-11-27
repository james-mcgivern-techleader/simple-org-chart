package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static com.jm.simpleorgchart.orgimport.OrganisationImportDraftControllerTests.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest({OrganisationImportDraftController.class, OrganisationImportWorkflowController.class, OrganisationImportDraftPreviewController.class,
 OrganisationImportPreviewController.class, OrganisationImportPreviewDraftController.class})
@Import({OrganisationImportDraftService.class, OrganisationImportPreviewService.class, OrganisationImportWorkflowSession.class,
 OrganisationImportDraftResponseFactory.class, OrganisationImportPreviewResponseFactory.class})
class OrganisationImportPreviewControllerTests {
 static final String EMPTY = "{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[]}";
 @Autowired MockMvc mvc;
 @MockitoBean OrganisationDataSnapshotReader reader;
 @MockitoBean OrganisationImportConfirmationService confirmation;
 @BeforeEach void setup() { when(reader.read()).thenReturn(OrganisationImportPreviewServiceTests.snapshot(12, "#2563eb")); when(reader.currentRevision()).thenReturn(12L); }
 @Test void generatesReadsResumesAndReturnsToDraftWithFreshIds() throws Exception {
  var session = new MockHttpSession(); var draft = uploadResult(session, EMPTY);
  var preview = generate(session, draft); String location = location(preview); String tag = tag(preview);
  mvc.perform(get(location(draft)).session(session).with(login(ACTOR))).andExpect(status().isNotFound());
  mvc.perform(get(location).session(session).with(login(ACTOR)).header("If-None-Match", tag)).andExpect(status().isNotModified());
	  mvc.perform(get("/api/imports/organisation/workflow").session(session).with(login(ACTOR))).andExpect(jsonPath("$.kind").value("preview"))
    .andExpect(jsonPath("$.preview.confirmable").value(true));
  var replacement = mvc.perform(transition(session, location + "/drafts").header("If-Match", tag)).andExpect(status().isCreated()).andReturn();
  assertThat(location(replacement)).startsWith("/api/imports/organisation/drafts/").isNotEqualTo(location(draft));
  mvc.perform(get(location).session(session).with(login(ACTOR))).andExpect(status().isNotFound());
 }
 @Test void incompleteChoicesReturn422AndCurrentDraft() throws Exception {
  var session = new MockHttpSession(); var draft = uploadResult(session, OrganisationImportPreviewServiceTests.JSON);
  mvc.perform(transition(session, location(draft) + "/previews").header("If-Match", tag(draft)))
	    .andExpect(status().isUnprocessableContent()).andExpect(header().string("ETag", tag(draft))).andExpect(jsonPath("$.workflow.draft.resolutionsComplete").value(false));
  mvc.perform(get(location(draft)).session(session).with(login(ACTOR))).andExpect(status().isOk());
 }
 @Test void invalidPreviewRemainsReadableButNotConfirmable() throws Exception {
  var session = new MockHttpSession(); var draft = uploadResult(session, EMPTY.replace("\"positions\":[],\"people\":[]", "\"positions\":[],\"people\":[{}]"));
  var result = mvc.perform(transition(session, location(draft) + "/previews").header("If-Match", tag(draft)))
	    .andExpect(status().isCreated()).andExpect(jsonPath("$.preview.valid").value(false)).andExpect(jsonPath("$.preview.confirmable").value(false))
	    .andExpect(jsonPath("$.preview.people[0].sourceIndex").value(0)).andExpect(jsonPath("$.preview.summary.invalidPeople").value(1)).andReturn();
  assertThat(result.getResponse().getContentAsString()).doesNotContain("snapshot", "document", "actorId");
 }
 @Test void staleGetChangesEtagAndRevalidationRequiresLatestRepresentation() throws Exception {
  var session = new MockHttpSession(); var preview = generate(session, uploadResult(session, EMPTY));
  when(reader.currentRevision()).thenReturn(13L); when(reader.read()).thenReturn(OrganisationImportPreviewServiceTests.snapshot(13, "#2563eb"));
  var stale = mvc.perform(get(location(preview)).session(session).with(login(ACTOR)).header("If-None-Match", tag(preview)))
	    .andExpect(status().isOk()).andExpect(jsonPath("$.preview.stale").value(true)).andExpect(jsonPath("$.preview.confirmable").value(false)).andReturn();
  mvc.perform(transition(session, location(preview) + "/revalidations").header("If-Match", tag(preview)))
	    .andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
  mvc.perform(transition(session, location(preview) + "/revalidations").header("If-Match", tag(stale)))
	    .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("preview")).andExpect(jsonPath("$.preview.capturedOrganisationRevision").value(13));
  mvc.perform(get(location(preview)).session(session).with(login(ACTOR))).andExpect(status().isNotFound());
 }
 @Test void colourDriftRegenerationReturnsDiscriminatedDraft() throws Exception {
  var session = new MockHttpSession(); var draft = uploadResult(session, OrganisationImportPreviewServiceTests.JSON);
  var saved = mvc.perform(update(session, location(draft), """
    {"existingEmailStrategy":"REPLACE","teamColourDecisions":[{"teamName":"Engineering","currentColour":"#2563eb","importedColour":"#4f46e5","resolution":"USE_IMPORTED"}]}
    """).header("If-Match", tag(draft))).andExpect(status().isOk()).andReturn();
  var preview = mvc.perform(transition(session, location(draft) + "/previews").header("If-Match", tag(saved))).andExpect(status().isCreated()).andReturn();
  when(reader.currentRevision()).thenReturn(13L); when(reader.read()).thenReturn(OrganisationImportPreviewServiceTests.snapshot(13, "#000000"));
  var current = mvc.perform(get(location(preview)).session(session).with(login(ACTOR))).andReturn();
  mvc.perform(transition(session, location(preview) + "/revalidations").header("If-Match", tag(current)))
	    .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("draft")).andExpect(jsonPath("$.draft.teamColourDecisions").isEmpty())
    .andExpect(jsonPath("$.draft.resolutionsComplete").value(false));
 }
 @ParameterizedTest @ValueSource(strings = {"", "*", "W/\"private\"", "\"one\", \"two\"", "\"bad value\"", "private@example.com"})
 void malformedHeadersAreRejectedWithoutReflection(String value) throws Exception {
  for (var path : paths()) {
   var result = mvc.perform(transition(new MockHttpSession(), path).header("If-Match", value)).andExpect(status().isBadRequest()).andReturn();
   assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com");
  }
 }
 @Test void allTransitionsRequireOneValidatorAndExactlyEmptyBody() throws Exception {
  for (var path : paths()) {
   mvc.perform(transition(new MockHttpSession(), path)).andExpect(status().isPreconditionRequired());
   mvc.perform(transition(new MockHttpSession(), path).header("If-Match", "\"one\"", "\"two\"")).andExpect(status().isBadRequest());
   for (var body : List.of(" ", "{}", "private@example.com", "_csrf=secret")) {
    var result = mvc.perform(transition(new MockHttpSession(), path).header("If-Match", "\"one\"").contentType("application/x-www-form-urlencoded").content(body))
      .andExpect(status().isBadRequest()).andReturn();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com", "secret");
   }
   mvc.perform(multipart(path).file(new MockMultipartFile("file", new byte[] {1})).with(login(ACTOR)).with(csrf().asHeader()).header("If-Match", "\"one\""))
     .andExpect(status().isBadRequest());
  }
 }
 @Test void foreignMissingAndSupersededPreviewIdsAreNotFound() throws Exception {
  var session = new MockHttpSession(); var preview = generate(session, uploadResult(session, EMPTY));
  mvc.perform(get(location(preview)).session(session).with(login(UUID.randomUUID()))).andExpect(status().isNotFound());
  mvc.perform(get(location(preview)).session(new MockHttpSession()).with(login(ACTOR))).andExpect(status().isNotFound());
  uploadResult(session, EMPTY);
  for (var suffix : List.of("/drafts", "/revalidations")) mvc.perform(transition(session, location(preview) + suffix).header("If-Match", tag(preview))).andExpect(status().isNotFound());
 }
 @Test void malformedPathsAreNeverReflected() throws Exception {
  for (var path : List.of("/api/imports/organisation/previews/private@example.com", "/api/imports/organisation/previews/1-1-1-1-1")) {
   assertThat(mvc.perform(get(path).with(login(ACTOR))).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString())
      .doesNotContain("private@example.com", "1-1-1-1-1");
   for (var suffix : List.of("/drafts", "/revalidations"))
    assertThat(mvc.perform(transition(new MockHttpSession(), path + suffix).header("If-Match", "\"one\"")).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString())
      .doesNotContain("private@example.com", "1-1-1-1-1");
  }
 }
 MvcResult uploadResult(MockHttpSession session, String json) throws Exception { return mvc.perform(upload(session, json, SETTINGS)).andExpect(status().isCreated()).andReturn(); }
 MvcResult generate(MockHttpSession session, MvcResult draft) throws Exception { return mvc.perform(transition(session, location(draft) + "/previews").header("If-Match", tag(draft))).andExpect(status().isCreated()).andReturn(); }
 static MockHttpServletRequestBuilder transition(MockHttpSession session, String path) { return post(path).session(session).with(login(ACTOR)).with(csrf().asHeader()); }
 static String location(MvcResult result) { return result.getResponse().getHeader("Location"); }
 static String tag(MvcResult result) { return result.getResponse().getHeader("ETag"); }
 static List<String> paths() { String id = "00000000-0000-0000-0000-000000000001"; return List.of("/api/imports/organisation/drafts/" + id + "/previews", "/api/imports/organisation/previews/" + id + "/drafts", "/api/imports/organisation/previews/" + id + "/revalidations"); }
}

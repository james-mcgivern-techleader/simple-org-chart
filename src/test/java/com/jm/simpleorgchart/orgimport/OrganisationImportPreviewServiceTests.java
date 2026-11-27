package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import com.jm.simpleorgchart.user.*;

class OrganisationImportPreviewServiceTests {
 static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
 static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000002");
 static final UUID ROLE = UUID.fromString("00000000-0000-0000-0000-000000000003");
 static final String JSON = """
{
  "orgVersion": 1,
  "teams": [
	{
	  "name": "Engineering",
	  "colour": "#4f46e5"
	}
  ],
  "jobRoles": [],
  "people": [],
  "positions": []
}
""";
 final OrganisationImportWorkflowSession session = new OrganisationImportWorkflowSession();
 final OrganisationDataSnapshotReader reader = mock(OrganisationDataSnapshotReader.class);
 final OrganisationImportDraftService drafts = new OrganisationImportDraftService(session, reader);
 final OrganisationImportPreviewService service = new OrganisationImportPreviewService(session, reader);
 @BeforeEach void setup() { when(reader.read()).thenReturn(snapshot(12, "#2563eb")); when(reader.currentRevision()).thenReturn(12L); }

 @Test void incompleteChoicesKeepTheExactDraft() {
  var draft = upload(JSON);
  assertThat(service.generate(ACTOR, draft.id(), draftTag(draft))).isSameAs(draft);
  assertThat(session.current(ACTOR)).contains(draft);
 }
 @Test void createsImmutablePreviewAndSupersedesDraft() {
  var draft = resolved(); var preview = generate(draft);
  assertThat(preview.id().version()).isEqualTo(7);
  assertThat(preview.id()).isNotEqualTo(draft.id());
  assertThat(service.get(ACTOR, preview.id()).confirmable()).isTrue();
  assertThatThrownBy(() -> drafts.get(ACTOR, draft.id())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  assertThatThrownBy(() -> service.get(UUID.randomUUID(), preview.id())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  assertThatThrownBy(() -> preview.teamColourDecisions().clear()).isInstanceOf(UnsupportedOperationException.class);
 }
 @Test void semanticallyInvalidDocumentRemainsReviewable() {
  var preview = generate(upload("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[{}]}"));
  var view = service.get(ACTOR, preview.id());
  assertThat(view.valid()).isFalse(); assertThat(view.confirmable()).isFalse();
  assertThat(preview.evaluation().issues()).anyMatch(issue -> "/people/0/email".equals(issue.location()));
  assertThat(preview.evaluation().review().people()).hasSize(1);
 }
 @Test void staleDraftAndWrongEtagDoNotTransition() {
  var draft = resolved();
  assertThatThrownBy(() -> service.generate(ACTOR, draft.id(), OrganisationImportDraftEtag.parse("\"wrong\""))).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  when(reader.currentRevision()).thenReturn(13L);
  assertThatThrownBy(() -> service.generate(ACTOR, draft.id(), draftTag(draft))).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  assertThat(session.current(ACTOR)).contains(draft);
 }
 @Test void returnToDraftPreservesDocumentPolicyAndUnchangedChoices() {
  var preview = generate(resolved());
  var draft = service.returnToDraft(ACTOR, preview.id(), previewTag(preview)).draft();
  assertThat(draft.id().version()).isEqualTo(7);
  assertThat(draft.document()).isEqualTo(preview.document());
  assertThat(draft.existingEmailStrategy()).isEqualTo(OrganisationExistingEmailStrategy.REPLACE);
  assertThat(draft.teamColourDecisions()).containsKey("engineering");
  assertThatThrownBy(() -> service.get(ACTOR, preview.id())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
 }
 @Test void colourDriftRegeneratesDraftWithoutOldDecision() {
  var preview = generate(resolved());
  when(reader.read()).thenReturn(snapshot(13, "#000000")); when(reader.currentRevision()).thenReturn(13L);
  var draft = (StoredOrganisationImportDraft) service.revalidate(ACTOR, preview.id(), previewTag(preview));
  assertThat(draft.snapshot().organisationRevision()).isEqualTo(13);
  assertThat(draft.teamColourDecisions()).isEmpty();
  assertThat(new OrganisationImportDraftView(draft).resolutionsComplete()).isFalse();
  assertThat(draft.teamColourConflicts().getFirst().currentColour()).isEqualTo("#000000");
  assertThatThrownBy(() -> service.get(ACTOR, preview.id())).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
 }
 @Test void removedConflictStillReturnsDraftWhenSavedTupleDrifts() {
  var preview = generate(resolved());
  when(reader.read()).thenReturn(snapshot(13, "#4f46e5")); when(reader.currentRevision()).thenReturn(13L);
  var result = service.revalidate(ACTOR, preview.id(), previewTag(preview));
  assertThat(result).isInstanceOf(StoredOrganisationImportDraft.class);
  assertThat(((StoredOrganisationImportDraft) result).teamColourDecisions()).isEmpty();
 }
 @Test void unchangedTupleSurvivesRegenerationIntoFreshPreview() {
  var preview = generate(resolved());
  when(reader.read()).thenReturn(snapshot(13, "#2563eb")); when(reader.currentRevision()).thenReturn(13L);
  var replacement = (StoredOrganisationImportPreview) service.revalidate(ACTOR, preview.id(), previewTag(preview));
  assertThat(replacement.id()).isNotEqualTo(preview.id());
  assertThat(replacement.snapshot().organisationRevision()).isEqualTo(13);
  assertThat(replacement.teamColourDecisions()).isEqualTo(preview.teamColourDecisions());
  assertThat(service.get(ACTOR, replacement.id()).confirmable()).isTrue();
 }
 @Test void changedPreconditionAndConfirmedPreviewCannotTransition() {
  var preview = generate(resolved()); var oldTag = previewTag(preview);
  when(reader.currentRevision()).thenReturn(13L);
  assertThatThrownBy(() -> service.revalidate(ACTOR, preview.id(), oldTag)).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  var confirmed = new StoredOrganisationImportPreview(preview.id(), ACTOR, preview.document(), preview.existingEmailStrategy(), preview.snapshot(), preview.teamColourDecisions(), preview.evaluation(), true);
  session.replace(confirmed);
  assertThatThrownBy(() -> service.revalidate(ACTOR, confirmed.id(), previewTag(confirmed))).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
  assertThatThrownBy(() -> service.returnToDraft(ACTOR, confirmed.id(), previewTag(confirmed))).isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
 }
 StoredOrganisationImportDraft upload(String json) { return drafts.create(ACTOR, json.getBytes(StandardCharsets.UTF_8), OrganisationExistingEmailStrategy.REPLACE).draft(); }
 StoredOrganisationImportDraft resolved() {
  var draft = upload(JSON);
  return drafts.updateResolutions(ACTOR, draft.id(), draftTag(draft), OrganisationExistingEmailStrategy.REPLACE,
	List.of(new TeamColourDecision("Engineering", "#2563eb", "#4f46e5", TeamColourResolution.USE_IMPORTED))).draft();
 }
 StoredOrganisationImportPreview generate(StoredOrganisationImportDraft draft) { return (StoredOrganisationImportPreview) service.generate(ACTOR, draft.id(), draftTag(draft)); }
 static OrganisationImportDraftEtag draftTag(StoredOrganisationImportDraft draft) { return OrganisationImportDraftEtag.parse(OrganisationImportDraftEtag.from(draft)); }
 OrganisationImportPreviewEtag previewTag(StoredOrganisationImportPreview preview) { return OrganisationImportPreviewEtag.parse(OrganisationImportPreviewEtag.from(service.view(preview))); }
 static StoredOrganisationImportPreview stored(UUID id, UUID actor) {
  var document = OrganisationImportFixtures.document( List.of(), List.of(), List.of());
  var baseline = snapshot(12, "#2563eb");
  return new StoredOrganisationImportPreview(id, actor, document, OrganisationExistingEmailStrategy.ERROR, baseline, Map.of(),
	new OrganisationImportEngine().evaluate(actor, document, OrganisationExistingEmailStrategy.ERROR, Map.of(), baseline), false);
 }
 static RevisionedOrganisationDataSnapshot snapshot(long revision, String colour) {
  return new RevisionedOrganisationDataSnapshot(revision, OrganisationImportFixtures.snapshot(List.of(new OrganisationDataSnapshot.PersonSnapshot(ACTOR, "Admin", EmailAddress.of("admin@example.com"), null, Set.of(UserRole.USER, UserRole.ADMIN), UserOnboardingState.PROFILE_PENDING)),
	List.of(new OrganisationDataSnapshot.TeamSnapshot(TEAM, "Engineering", colour)), List.of(new OrganisationDataSnapshot.JobRoleSnapshot(ROLE, "Engineer"))));
 }
}

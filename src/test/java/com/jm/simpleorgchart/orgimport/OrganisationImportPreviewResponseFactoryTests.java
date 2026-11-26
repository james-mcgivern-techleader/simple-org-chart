package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OrganisationImportPreviewResponseFactoryTests {
 @Test void responseIncludesExactReviewCountsAndNoInternalState() {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup();
  var preview = fixture.generate(fixture.resolved());
  var response = new OrganisationImportPreviewResponseFactory().create(fixture.service.view(preview));
  assertThat(response.summary().declaredTeams()).isEqualTo(1);
  assertThat(response.summary().recolouredTeams()).isEqualTo(1);
  assertThat(response.summary().proposedAdministratorCount()).isEqualTo(1);
  assertThat(response.catalogues().recolouredTeams().getFirst().currentColour()).isEqualTo("#2563eb");
  assertThat(response.catalogues().recolouredTeams().getFirst().colour()).isEqualTo("#4f46e5");
  var json = JsonMapper.builder().build().writeValueAsString(response);
  assertThat(json).doesNotContain("actorId", "snapshot", "document", "proposal", "onboardingState");
 }
 @Test void summaryCountsEveryDeclaredActionAndCatalogueEffect() {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup();
  var baseline = OrganisationImportPreviewServiceTests.snapshot(12, "#2563eb");
  var snapshot = baseline.snapshot();
  var people = new ArrayList<>(snapshot.people());
  people.add(new OrganisationDataSnapshot.PersonSnapshot(UUID.randomUUID(), "Before", com.jm.simpleorgchart.user.EmailAddress.of("existing@example.com"), null, Set.of(com.jm.simpleorgchart.user.UserRole.USER), com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING));
  var teams = new ArrayList<>(snapshot.teams()); teams.add(new OrganisationDataSnapshot.TeamSnapshot(UUID.randomUUID(), "Same", "#ffffff"));
  org.mockito.Mockito.when(fixture.reader.read()).thenReturn(new RevisionedOrganisationDataSnapshot(12, OrganisationImportFixtures.snapshot(people, teams, snapshot.jobRoles())));
  var draft = fixture.upload("""
{
  "orgVersion": 1,
  "teams": [
	{
	  "name": "Engineering",
	  "colour": "#4f46e5"
	},
	{
	  "name": "Same",
	  "colour": "#ffffff"
	},
	{
	  "name": "New",
	  "colour": "#000000"
	}
  ],
  "jobRoles": [
	{
	  "name": "Engineer"
	},
	{
	  "name": "New Role"
	}
  ],
  "people": [
	{
	  "fullName": "Admin",
	  "email": "admin@example.com",
	  "supplierName": null,
	  "administrator": true
	},
	{
	  "fullName": "After",
	  "email": "existing@example.com",
	  "supplierName": null,
	  "administrator": false
	},
	{
	  "fullName": "New",
	  "email": "new@example.com",
	  "supplierName": null,
	  "administrator": false
	},
	{}
  ],
  "positions": [
	{
	  "id": "e64c7d89-f26b-3197-aefa-854d13d7dd61",
	  "jobRole": "Engineer",
	  "team": null,
	  "managerPositionId": null,
	  "occupantEmail": "admin@example.com"
	},
	{
	  "id": "3a1945ea-bb93-34ab-9c9a-ce2750a6d09e",
	  "jobRole": "Engineer",
	  "team": null,
	  "managerPositionId": null,
	  "occupantEmail": "existing@example.com"
	},
	{
	  "id": "b681d72f-eaf8-3f6a-93d9-a8ab86679ec3",
	  "jobRole": "New Role",
	  "team": "New",
	  "managerPositionId": null,
	  "occupantEmail": "new@example.com"
	}
  ]
}
""");
  draft = fixture.drafts.updateResolutions(OrganisationImportPreviewServiceTests.ACTOR, draft.id(), OrganisationImportPreviewServiceTests.draftTag(draft),
	OrganisationExistingEmailStrategy.REPLACE, List.of(new TeamColourDecision("Engineering", "#2563eb", "#4f46e5", TeamColourResolution.USE_IMPORTED))).draft();
  var preview = fixture.generate(draft);
  var response = new OrganisationImportPreviewResponseFactory().create(fixture.service.view(preview));
  assertThat(response.summary()).isEqualTo(new OrganisationImportPreviewResponse.Summary(4, 3, 2, 1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1, 3, 1, 0, 2, 0, 1, 0));
  assertThat(response.people().get(1).overwriteFields()).containsExactly(OrganisationImportReviewFactory.OverwriteField.FULL_NAME);
  assertThat(response.people().get(0).overwriteFields()).isEmpty();
  var editable = fixture.service.returnToDraft(OrganisationImportPreviewServiceTests.ACTOR, preview.id(), fixture.previewTag(preview)).draft();
  editable = fixture.drafts.updateResolutions(OrganisationImportPreviewServiceTests.ACTOR, editable.id(), OrganisationImportPreviewServiceTests.draftTag(editable),
	OrganisationExistingEmailStrategy.SKIP, editable.teamColourDecisions().values().stream().toList()).draft();
  var skipped = fixture.generate(editable);
  var skipResponse = new OrganisationImportPreviewResponseFactory().create(fixture.service.view(skipped));
  assertThat(skipResponse.summary().skippedPeople()).isEqualTo(2);
  assertThat(skipResponse.summary().replacedPeople()).isZero();
  assertThat(skipResponse.summary().noChangePeople()).isZero();
 }
 @Test void etagAndConfirmabilityFollowCurrentRevisionAndConfirmedState() {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup();
  var preview = fixture.generate(fixture.resolved());
  var current = new OrganisationImportPreviewView(preview, 12);
  var stale = new OrganisationImportPreviewView(preview, 13);
  assertThat(current.confirmable()).isTrue(); assertThat(stale.stale()).isTrue(); assertThat(stale.confirmable()).isFalse();
  assertThat(OrganisationImportPreviewEtag.from(current)).isNotEqualTo(OrganisationImportPreviewEtag.from(stale));
  var confirmed = new StoredOrganisationImportPreview(preview.id(), preview.actorId(), preview.document(), preview.existingEmailStrategy(), preview.snapshot(), preview.teamColourDecisions(), preview.evaluation(), true);
  var done = new OrganisationImportPreviewView(confirmed, 12);
  assertThat(done.confirmable()).isFalse(); assertThat(done.revalidatable()).isFalse();
  assertThat(OrganisationImportPreviewEtag.from(done)).isNotEqualTo(OrganisationImportPreviewEtag.from(current));
 }
 @Test void invalidFieldsAreRedactedAndZeroBasedRowsAreRetained() {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup();
  var preview = fixture.generate(fixture.upload("""
{
  "orgVersion": 1,
  "teams": [],
  "jobRoles": [],
  "people": [
	{
	  "fullName": "Name",
	  "email": "private-invalid",
	  "supplierName": null,
	  "administrator": false
	}
  ],
  "positions": [
	{
	  "id": "b5786e0b-0c26-3831-a1d5-5995b210e010",
	  "jobRole": "Engineer",
	  "team": null,
	  "managerPositionId": null,
	  "occupantEmail": "private-invalid"
	}
  ]
}
"""));
  var response = new OrganisationImportPreviewResponseFactory().create(fixture.service.view(preview));
  assertThat(response.people().getFirst().sourceIndex()).isZero();
  assertThat(response.people().getFirst().location()).isEqualTo("/people/0");
  assertThat(response.summary().invalidPeople()).isEqualTo(1);
  assertThat(response.summary().declaredPeople()).isEqualTo(1);
  assertThat(JsonMapper.builder().build().writeValueAsString(response)).doesNotContain("private-invalid");
 }
}

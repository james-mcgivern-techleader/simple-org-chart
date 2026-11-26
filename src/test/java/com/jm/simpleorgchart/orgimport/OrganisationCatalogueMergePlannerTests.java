package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class OrganisationCatalogueMergePlannerTests {

	private static final UUID ENGINEERING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID ENGINEER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private final OrganisationCatalogueMergePlanner planner = new OrganisationCatalogueMergePlanner();

	@Test
	void createsUnusedDeclaredCataloguesAndReusesMatchingCataloguesWithExistingSpelling() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(new OrganisationDocumentV1.TeamEntry(" Product ", "#AABBCC"),
						new OrganisationDocumentV1.TeamEntry("engineering", "#123456")),
				List.of(new OrganisationDocumentV1.JobRoleEntry("Designer"),
						new OrganisationDocumentV1.JobRoleEntry("engineer")),
				List.of()), snapshot(), Map.of());

		assertThat(plan.teamsToCreate()).containsExactly(new ProposedOrganisationTeam(
				new OrganisationImportReference.Proposed("product"), "Product", "#aabbcc", 0));
		assertThat(plan.reusedTeams()).containsExactly(new ProposedOrganisationTeam(
				new OrganisationImportReference.Existing(ENGINEERING_ID), "Engineering", "#123456", 1));
		assertThat(plan.jobRolesToCreate()).containsExactly(new ProposedOrganisationJobRole(
				new OrganisationImportReference.Proposed("designer"), "Designer", 0));
		assertThat(plan.reusedJobRoles()).containsExactly(new ProposedOrganisationJobRole(
				new OrganisationImportReference.Existing(ENGINEER_ID), "Engineer", 1));
		assertThat(plan.teamColourUpdates()).isEmpty();
		assertThat(plan.teamColourConflicts()).isEmpty();
		assertThat(plan.issues()).isEmpty();
	}

	@Test
	void leavesMatchingCanonicalTeamColourAsANoOp() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(new OrganisationDocumentV1.TeamEntry("engineering", "#123456")), List.of(), List.of()),
				snapshot(), Map.of());

		assertThat(plan.reusedTeams()).containsExactly(new ProposedOrganisationTeam(
				new OrganisationImportReference.Existing(ENGINEERING_ID), "Engineering", "#123456", 0));
		assertThat(plan.teamColourUpdates()).isEmpty();
		assertThat(plan.teamColourConflicts()).isEmpty();
	}

	@Test
	void requiresAnExplicitResolutionForADifferentExistingTeamColour() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(new OrganisationDocumentV1.TeamEntry("engineering", "#aabbcc")), List.of(), List.of()),
				snapshot(), Map.of());

		assertThat(plan.reusedTeams()).isEmpty();
		assertThat(plan.teamColourUpdates()).isEmpty();
		assertThat(plan.teamColourConflicts()).containsExactly(
				new TeamColourConflict("Engineering", "#123456", "#aabbcc"));
	}

	@Test
	void appliesEachExplicitTeamColourResolution() {
		OrganisationDocumentV1 document = document(
				List.of(new OrganisationDocumentV1.TeamEntry("engineering", "#aabbcc")), List.of(), List.of());

		OrganisationCataloguePlan keepCurrent = planner.plan(document, snapshot(),
				Map.of("engineering", decision("Engineering", "#123456", "#aabbcc", TeamColourResolution.KEEP_CURRENT)));
		OrganisationCataloguePlan useImported = planner.plan(document, snapshot(),
				Map.of("engineering", decision("Engineering", "#123456", "#aabbcc", TeamColourResolution.USE_IMPORTED)));

		assertThat(keepCurrent.reusedTeams()).containsExactly(new ProposedOrganisationTeam(
				new OrganisationImportReference.Existing(ENGINEERING_ID), "Engineering", "#123456", 0));
		assertThat(keepCurrent.teamColourUpdates()).isEmpty();
		assertThat(useImported.reusedTeams()).isEmpty();
		assertThat(useImported.teamColourUpdates()).containsExactly(new ProposedOrganisationTeam(
				new OrganisationImportReference.Existing(ENGINEERING_ID), "Engineering", "#aabbcc", 0));
		assertThat(useImported.teamColourConflicts()).isEmpty();
	}

	@Test
	void treatsAResolutionCapturedAgainstADifferentColourPairAsUnresolved() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(new OrganisationDocumentV1.TeamEntry("engineering", "#bbccdd")), List.of(), List.of()), snapshot(),
				Map.of("engineering", decision("Engineering", "#123456", "#aabbcc", TeamColourResolution.USE_IMPORTED)));

		assertThat(plan.teamColourUpdates()).isEmpty();
		assertThat(plan.teamColourConflicts()).containsExactly(
				new TeamColourConflict("Engineering", "#123456", "#bbccdd"));
	}

	@Test
	void reportsUnresolvedPositionCatalogueReferencesWithoutCreatingAnythingFromInvalidDeclarations() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(new OrganisationDocumentV1.TeamEntry("Engineering", "not-a-colour")),
				List.of(new OrganisationDocumentV1.JobRoleEntry(" ")),
				List.of(new OrganisationDocumentV1.PersonEntry("Ada", "ada@example.com", null, false))), snapshot(), Map.of());

		assertThat(plan.teamsToCreate()).isEmpty();
		assertThat(plan.teamColourConflicts()).isEmpty();
		assertThat(plan.jobRolesToCreate()).isEmpty();
		assertThat(plan.issues()).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).contains(
				tuple(OrganisationImportIssueCode.INVALID_COLOUR, "/teams/0/colour"),
				tuple(OrganisationImportIssueCode.BLANK_VALUE, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.JOB_ROLE_NOT_FOUND, "/positions/0/jobRole"),
				tuple(OrganisationImportIssueCode.TEAM_NOT_FOUND, "/positions/0/team"));
	}

	@Test
	void doesNotLetANormalizedDuplicateDeclarationResolveAPositionReference() {
		OrganisationCataloguePlan plan = planner.plan(document(
				List.of(
						new OrganisationDocumentV1.TeamEntry(" Engineering ", "#123456"),
						new OrganisationDocumentV1.TeamEntry("engineering", "#123456")),
				List.of(
						new OrganisationDocumentV1.JobRoleEntry(" Engineer "),
						new OrganisationDocumentV1.JobRoleEntry("engineer")),
				List.of(new OrganisationDocumentV1.PersonEntry("Ada", "ada@example.com", null, false))), OrganisationImportFixtures.snapshot(List.of(), List.of(), List.of()), Map.of());

		assertThat(plan.teamsToCreate()).isEmpty();
		assertThat(plan.jobRolesToCreate()).isEmpty();
		assertThat(plan.issues()).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).contains(
				tuple(OrganisationImportIssueCode.TEAM_NOT_FOUND, "/positions/0/team"),
				tuple(OrganisationImportIssueCode.JOB_ROLE_NOT_FOUND, "/positions/0/jobRole"));
	}

	private static OrganisationDocumentV1 document(
			List<OrganisationDocumentV1.TeamEntry> teams,
			List<OrganisationDocumentV1.JobRoleEntry> jobRoles,
			List<OrganisationDocumentV1.PersonEntry> people) {
		return new OrganisationDocumentV1(1, teams, jobRoles,
			people.stream().map(person -> new OrganisationDocumentV1.PositionEntry(OrganisationImportFixtures.positionId(person.email()).toString(),
				jobRoles.size() > 1 ? "Engineer" : "Missing role", teams.size() > 1 ? "Engineering" : "Missing team", null, person.email())).toList(), people);
	}

	private static OrganisationDataSnapshot snapshot() {
		return OrganisationImportFixtures.snapshot(List.of(),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(ENGINEERING_ID, "Engineering", "#123456")),
				List.of(new OrganisationDataSnapshot.JobRoleSnapshot(ENGINEER_ID, "Engineer")));
	}

	private static TeamColourDecision decision(
			String teamName,
			String currentColour,
			String importedColour,
			TeamColourResolution resolution) {
		return new TeamColourDecision(teamName, currentColour, importedColour, resolution);
	}
}

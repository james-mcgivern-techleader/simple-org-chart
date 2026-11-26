package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;

class ImportCatalogueResolverTests {

	private static final UUID TEAM_ID = UUID.fromString("00000000-0000-0000-0000-000000000201");
	private static final UUID JOB_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000202");

	private final ImportCatalogueResolver resolver = new ImportCatalogueResolver();

	@Test
	void matchesExistingCataloguesByStrippedRootLowercaseKeyWithoutCreatingProposals() {
		ImportTeamSnapshot existingTeam = new ImportTeamSnapshot(TEAM_ID, " Engineering ", "#123456");
		ImportJobRoleSnapshot existingJobRole = new ImportJobRoleSnapshot(JOB_ROLE_ID, "ENGINEER");
		UserImportSnapshot snapshot = snapshot(List.of(existingTeam), List.of(existingJobRole));

		ResolvedImportCatalogues result = resolver.resolve(
				List.of(candidateAt(2, "\tengineering\n", " engineer ")), snapshot);

		assertThat(result.candidates()).singleElement().satisfies(candidate -> {
			assertThat(candidate.team()).isEqualTo(new TeamImportReference.Existing(TEAM_ID));
			assertThat(candidate.jobRole()).isEqualTo(new JobRoleImportReference.Existing(JOB_ROLE_ID));
		});
		assertThat(result.proposedTeams()).isEmpty();
		assertThat(result.proposedJobRoles()).isEmpty();
		assertThat(snapshot.teams()).containsExactly(existingTeam);
		assertThat(snapshot.jobRoles()).containsExactly(existingJobRole);
	}

	@Test
	void earliestLogicalRecordProvidesOneSharedJobRoleProposalWhileCandidateOrderIsPreserved() {
		ImportCandidate recordFour = candidateAt(4, null, "ENGINEER");
		ImportCandidate recordThree = candidateAt(3, null, " engineer ");
		ImportCandidate recordTwo = candidateAt(2, null, "Engineer");

		ResolvedImportCatalogues result = resolver.resolve(
				List.of(recordFour, recordThree, recordTwo), emptySnapshot());

		assertThat(result.proposedJobRoles()).singleElement().satisfies(proposal -> {
			assertThat(proposal.reference()).isEqualTo(new JobRoleImportReference.Proposed("engineer"));
			assertThat(proposal.name()).isEqualTo("Engineer");
			assertThat(proposal.sourceRecord()).isEqualTo(2);
		});
		assertThat(result.candidates()).extracting(ResolvedImportCandidate::recordNumber)
				.containsExactly(4L, 3L, 2L);
		JobRoleImportReference proposalReference = result.proposedJobRoles().getFirst().reference();
		assertThat(result.candidates()).allSatisfy(candidate ->
				assertThat(candidate.jobRole()).isSameAs(proposalReference));
	}

	@Test
	void keepsTeamAndJobRoleKeySpacesIndependentAndLeavesBlankTeamUnresolved() {
		UserImportSnapshot snapshot = snapshot(
				List.of(), List.of(new ImportJobRoleSnapshot(JOB_ROLE_ID, "Engineer")));

		ResolvedImportCatalogues result = resolver.resolve(List.of(
				candidateAt(2, " Engineer ", " engineer "),
				candidateAt(3, null, "Analyst")), snapshot);

		assertThat(result.candidates()).satisfiesExactly(
				first -> {
					assertThat(first.team()).isEqualTo(new TeamImportReference.Proposed("engineer"));
					assertThat(first.jobRole()).isEqualTo(new JobRoleImportReference.Existing(JOB_ROLE_ID));
				},
				second -> {
					assertThat(second.team()).isNull();
					assertThat(second.jobRole()).isEqualTo(new JobRoleImportReference.Proposed("analyst"));
				});
		assertThat(result.proposedTeams()).singleElement().satisfies(team -> {
			assertThat(team.name()).isEqualTo("Engineer");
			assertThat(team.colour()).isEqualTo("#ffffff");
		});
		assertThat(result.proposedJobRoles()).singleElement().extracting(ProposedJobRole::name)
				.isEqualTo("Analyst");
	}

	@Test
	void ordersProposalsByFirstApplicableLogicalRecordRatherThanCandidateListOrder() {
		ResolvedImportCatalogues result = resolver.resolve(List.of(
				candidateAt(10, "Platform", "Lead"),
				candidateAt(7, " platform ", " LEAD "),
				candidateAt(5, "Experience", "Engineer")), emptySnapshot());

		assertThat(result.proposedTeams())
				.extracting(ProposedTeam::name, ProposedTeam::sourceRecord, ProposedTeam::colour)
				.containsExactly(
						tuple("Experience", 5L, "#ffffff"),
						tuple("platform", 7L, "#ffffff"));
		assertThat(result.proposedJobRoles())
				.extracting(ProposedJobRole::name, ProposedJobRole::sourceRecord)
				.containsExactly(tuple("Engineer", 5L), tuple("LEAD", 7L));
	}

	@Test
	void carriesEveryCandidateScalarIntoTheResolvedCandidate() {
		UUID existingUserId = UUID.fromString("00000000-0000-0000-0000-000000000203");
		EmailAddress email = EmailAddress.of("ada@example.com");
		EmailAddress managerEmail = EmailAddress.of("manager@example.com");
		ImportCandidate candidate = new ImportCandidate(8, existingUserId, "Ada Lovelace", email, managerEmail,
				"Research", "Principal Engineer", "Analytical Engines", Set.of(USER, ADMIN));

		ResolvedImportCatalogues result = resolver.resolve(List.of(candidate), emptySnapshot());

		assertThat(result.candidates()).containsExactly(new ResolvedImportCandidate(
				8, existingUserId, "Ada Lovelace", email, managerEmail,
				new TeamImportReference.Proposed("research"),
				new JobRoleImportReference.Proposed("principal engineer"),
				"Analytical Engines", Set.of(USER, ADMIN)));
	}

	@Test
	void resultCollectionsAreDefensiveImmutableCopies() {
		ResolvedImportCatalogues resolved = resolver.resolve(
				List.of(candidateAt(2, "Engineering", "Engineer")), emptySnapshot());
		List<ResolvedImportCandidate> candidates = new ArrayList<>(resolved.candidates());
		List<ProposedTeam> teams = new ArrayList<>(resolved.proposedTeams());
		List<ProposedJobRole> jobRoles = new ArrayList<>(resolved.proposedJobRoles());
		ResolvedImportCatalogues copied = new ResolvedImportCatalogues(candidates, teams, jobRoles);

		candidates.clear();
		teams.clear();
		jobRoles.clear();

		assertThat(copied.candidates()).hasSize(1);
		assertThat(copied.proposedTeams()).hasSize(1);
		assertThat(copied.proposedJobRoles()).hasSize(1);
		assertThatThrownBy(() -> copied.candidates().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copied.proposedTeams().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copied.proposedJobRoles().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private static ImportCandidate candidateAt(long recordNumber, String teamName, String jobRoleName) {
		return new ImportCandidate(recordNumber, null, "User " + recordNumber,
				EmailAddress.of("user" + recordNumber + "@example.com"), null, teamName, jobRoleName, null, Set.of(USER));
	}

	private static UserImportSnapshot snapshot(
			List<ImportTeamSnapshot> teams, List<ImportJobRoleSnapshot> jobRoles) {
		return new UserImportSnapshot(List.of(), List.of(), teams, jobRoles);
	}

	private static UserImportSnapshot emptySnapshot() {
		return snapshot(List.of(), List.of());
	}

	private static org.assertj.core.groups.Tuple tuple(Object... values) {
		return org.assertj.core.groups.Tuple.tuple(values);
	}
}

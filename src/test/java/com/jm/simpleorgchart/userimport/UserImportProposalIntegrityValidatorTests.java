package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROVISIONED;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.PlannedPerson;

class UserImportProposalIntegrityValidatorTests {

	private static final JobRoleImportReference.Existing ENGINEER = new JobRoleImportReference.Existing(id(101));
	private static final TeamImportReference.Proposed PLATFORM = new TeamImportReference.Proposed("platform");
	private static final JobRoleImportReference.Proposed ARCHITECT =
			new JobRoleImportReference.Proposed("architect");
	private final UserImportProposalIntegrityValidator validator = new UserImportProposalIntegrityValidator();

	@Test
	void acceptsACompleteProposalWithRetainedProvisionedUsersAndForwardManagerReferences() {
		PlannedPerson provisioned = user(existing(1), null, "Provisioned", "provisioned", proposed("lead"),
				null, null, Set.of(USER, ADMIN), PROVISIONED);
		PlannedPerson report = user(proposed("report"), 2L, "Report", "report", proposed("lead"),
				PLATFORM, ARCHITECT, Set.of(USER), PROFILE_PENDING);
		PlannedPerson lead = user(proposed("lead"), 3L, "Lead", "lead", null,
				PLATFORM, ARCHITECT, Set.of(USER), PROFILE_PENDING);
		UserImportProposal proposal = ImportTestFixtures.proposal(
				ImportTestFixtures.organisation(List.of(provisioned, report, lead)),
				List.of(new ProposedJobRole(ARCHITECT, "Architect", 2)),
				List.of(new ProposedTeam(PLATFORM, "Platform", "#123456", 2)),
				List.of(report, lead),
				List.of());

		assertThatCode(() -> validator.validate(proposal)).doesNotThrowAnyException();
	}

	@Test
	void acceptsProposalsCreatedByTheImportEngine() {
		UserImportSnapshot snapshot = ImportTestFixtures.snapshot(
				List.of(new StoredPerson(id(1), "Actor", email("actor"), null, null, id(101), null,
						Set.of(USER, ADMIN), COMPLETE)),
				List.of(),
				List.of(new ImportJobRoleSnapshot(id(101), "Engineer")));
		String csv = "Name,Email,Job,Manager,Team,Supplier,Admin\n"
				+ "Report,report@example.com,Architect,lead@example.com,Platform,,false\n"
				+ "Lead,lead@example.com,Architect,actor@example.com,Platform,,false\n";
		UserImportRequest request = new UserImportRequest(csv.getBytes(StandardCharsets.UTF_8),
				new UserImportMappings("{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}",
						"Admin"),
				ExistingEmailStrategy.ERROR, id(1), snapshot);
		ImportEvaluation result = new UserImportEngine().evaluate(request);

		assertThat(result).isInstanceOf(ImportEvaluation.Accepted.class);
		UserImportProposal proposal = ((ImportEvaluation.Accepted) result).proposal();
		assertThatCode(() -> validator.validate(proposal)).doesNotThrowAnyException();
	}

	@Test
	void rejectsDuplicateReferencesInTheCompleteOrganisation() {
		PlannedPerson actor = admin();
		PlannedPerson duplicate = user(existing(1), null, "Duplicate", "duplicate", null, null, ENGINEER,
				Set.of(USER), COMPLETE);

		assertInvalid(proposal(List.of(actor, duplicate), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsDuplicateEmailsInTheCompleteOrganisation() {
		PlannedPerson actor = admin();
		PlannedPerson duplicate = user(existing(2), null, "Duplicate", "actor", null, null, ENGINEER,
				Set.of(USER), COMPLETE);

		assertInvalid(proposal(List.of(actor, duplicate), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsChangedOrganisationUsersMissingFromTheChangedLists() {
		PlannedPerson changed = user(existing(1), 2L, "Actor", "actor", null, null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);

		assertInvalid(proposal(List.of(changed), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsPlannedPersonsWithoutSourceRecordsEvenWhenAbsentFromChangedLists() {
		PlannedPerson actor = admin();
		PlannedPerson sourceLess = user(proposed("new"), null, "New", "new", existing(1), null, ENGINEER,
				Set.of(USER), PROFILE_PENDING);

		assertInvalid(proposal(List.of(actor, sourceLess), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsUnchangedUsersIncludedInAChangedList() {
		PlannedPerson actor = admin();

		assertInvalid(proposal(List.of(actor), List.of(), List.of(), List.of(), List.of(actor)));
	}

	@Test
	void rejectsChangedUsersClassifiedByTheWrongReferenceKind() {
		PlannedPerson replacement = user(existing(1), 2L, "Actor", "actor", null, null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);

		assertInvalid(proposal(List.of(replacement), List.of(), List.of(), List.of(replacement), List.of()));
	}

	@Test
	void rejectsChangedUsersThatClaimTheSameSourceRecord() {
		PlannedPerson actor = user(existing(1), 2L, "Actor", "actor", null, null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);
		PlannedPerson added = user(proposed("new"), 2L, "New", "new", existing(1), null, ENGINEER,
				Set.of(USER), PROFILE_PENDING);

		assertInvalid(proposal(List.of(actor, added), List.of(), List.of(), List.of(added), List.of(actor)));
	}

	@Test
	void rejectsPlannedPersonsWhoseReferenceDoesNotMatchTheirNormalizedEmail() {
		PlannedPerson actor = admin();
		PlannedPerson changed = user(proposed("reference"), 2L, "New", "different", existing(1), null, ENGINEER,
				Set.of(USER), PROFILE_PENDING);

		assertInvalid(proposal(List.of(actor, changed), List.of(), List.of(), List.of(changed), List.of()));
	}

	@Test
	void rejectsMalformedUserReferencesWithTheSanitizedMessage() {
		PlannedPerson malformed = user(new UserImportReference.Proposed(null), 2L, "Actor", "actor", null, null,
				ENGINEER, Set.of(USER, ADMIN), PROFILE_PENDING);

		assertInvalid(proposal(List.of(malformed), List.of(), List.of(), List.of(malformed), List.of()));
	}

	@Test
	void rejectsMalformedTeamReferencesWithTheSanitizedMessage() {
		TeamImportReference.Proposed malformedReference = new TeamImportReference.Proposed(null);
		PlannedPerson actor = user(existing(1), null, "Actor", "actor", null, malformedReference, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);

		assertInvalid(proposal(List.of(actor), List.of(),
				List.of(new ProposedTeam(malformedReference, "Platform", "#123456", 2)), List.of(), List.of()));
	}

	@Test
	void rejectsMalformedJobRoleReferencesWithTheSanitizedMessage() {
		JobRoleImportReference.Proposed malformedReference = new JobRoleImportReference.Proposed(null);
		PlannedPerson actor = user(existing(1), null, "Actor", "actor", null, null, malformedReference,
				Set.of(USER, ADMIN), COMPLETE);

		assertInvalid(proposal(List.of(actor),
				List.of(new ProposedJobRole(malformedReference, "Engineer", 2)), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsMissingProposedTeamEntries() {
		PlannedPerson actor = admin();
		PlannedPerson changed = user(proposed("new"), 2L, "New", "new", existing(1), PLATFORM, ENGINEER,
				Set.of(USER), PROFILE_PENDING);

		assertInvalid(proposal(List.of(actor, changed), List.of(), List.of(), List.of(changed), List.of()));
	}

	@Test
	void rejectsMissingProposedJobRoleEntries() {
		PlannedPerson actor = admin();
		PlannedPerson changed = user(proposed("new"), 2L, "New", "new", existing(1), null, ARCHITECT,
				Set.of(USER), PROFILE_PENDING);

		assertInvalid(proposal(List.of(actor, changed), List.of(), List.of(), List.of(changed), List.of()));
	}

	@Test
	void rejectsUnresolvedManagerReferences() {
		PlannedPerson actor = user(existing(1), null, "Actor", "actor", existing(99), null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);

		assertInvalid(proposal(List.of(actor), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsReportingCycles() {
		PlannedPerson first = user(existing(1), null, "First", "first", existing(2), null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);
		PlannedPerson second = user(existing(2), null, "Second", "second", existing(1), null, ENGINEER,
				Set.of(USER), COMPLETE);

		assertInvalid(proposal(List.of(first, second), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsCompleteOrganisationsWithoutAnAdministrator() {
		PlannedPerson user = user(existing(1), null, "User", "user", null, null, ENGINEER,
				Set.of(USER), COMPLETE);

		assertInvalid(proposal(List.of(user), List.of(), List.of(), List.of(), List.of()));
	}

	@Test
	void validatesDeepReportingGraphsWithoutUsingTheJavaCallStack() {
		List<PlannedPerson> users = new ArrayList<>();
		for (int index = 0; index < 20_000; index++) {
			UserImportReference reference = existing(index + 1);
			UserImportReference manager = index == 19_999 ? null : existing(index + 2);
			Set<com.jm.simpleorgchart.user.UserRole> roles = index == 0 ? Set.of(USER, ADMIN) : Set.of(USER);
			users.add(user(reference, null, "User " + index, "user" + index, manager, null, ENGINEER,
					roles, COMPLETE));
		}

		assertThatCode(() -> validator.validate(
				proposal(users, List.of(), List.of(), List.of(), List.of())))
				.doesNotThrowAnyException();
	}

	private void assertInvalid(UserImportProposal proposal) {
		assertThatThrownBy(() -> validator.validate(proposal))
				.isExactlyInstanceOf(InvalidUserImportProposalException.class)
				.hasMessage("User import proposal is invalid");
	}

	private static UserImportProposal proposal(List<PlannedPerson> users,
			List<ProposedJobRole> jobRoles,
			List<ProposedTeam> teams,
			List<PlannedPerson> newUsers,
			List<PlannedPerson> replacements) {
		return ImportTestFixtures.proposal(ImportTestFixtures.organisation(users), jobRoles, teams, newUsers, replacements);
	}

	private static PlannedPerson admin() {
		return user(existing(1), null, "Actor", "actor", null, null, ENGINEER,
				Set.of(USER, ADMIN), COMPLETE);
	}

	private static PlannedPerson user(UserImportReference reference, Long sourceRecord, String fullName, String email,
			UserImportReference manager, TeamImportReference team, JobRoleImportReference jobRole,
			Set<com.jm.simpleorgchart.user.UserRole> roles,
			com.jm.simpleorgchart.user.UserOnboardingState onboardingState) {
		return new PlannedPerson(reference, sourceRecord, fullName, email(email), manager, team, jobRole, null, roles,
				onboardingState);
	}

	private static UserImportReference.Existing existing(int value) {
		return new UserImportReference.Existing(id(value));
	}

	private static UserImportReference.Proposed proposed(String local) {
		return new UserImportReference.Proposed(email(local));
	}

	private static EmailAddress email(String local) {
		return EmailAddress.of(local + "@example.com");
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}
}

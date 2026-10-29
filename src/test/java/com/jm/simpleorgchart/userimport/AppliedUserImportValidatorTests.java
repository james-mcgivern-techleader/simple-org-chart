package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

class AppliedUserImportValidatorTests {

	private static final UserImportReference.Existing ACTOR = existing(1);
	private static final UserImportReference.Proposed LEAD = proposed("lead");
	private static final TeamImportReference.Proposed PLATFORM = new TeamImportReference.Proposed("platform");
	private static final JobRoleImportReference.Proposed ENGINEER =
			new JobRoleImportReference.Proposed("engineer");
	private static final UUID LEAD_ID = id(2);
	private static final UUID PLATFORM_ID = id(11);
	private static final UUID ENGINEER_ID = id(21);
	private final AppliedUserImportValidator validator = new AppliedUserImportValidator();

	@Test
	void acceptsTheExactMaterializedOrganisationAfterResolvingEveryReference() {
		assertThatCode(() -> validator.validate(proposal(), references(), actual(actor(), lead())))
				.doesNotThrowAnyException();
	}

	@Test
	void rejectsAFullNameMismatch() {
		ImportUserSnapshot changed = copy(lead(), "Changed Lead", lead().email(), lead().managerId(),
				lead().teamId(), lead().jobRoleId(), lead().supplierName(), lead().roles(), lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsANormalizedEmailMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), email("changed"), lead().managerId(),
				lead().teamId(), lead().jobRoleId(), lead().supplierName(), lead().roles(), lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsAManagerMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), null,
				lead().teamId(), lead().jobRoleId(), lead().supplierName(), lead().roles(), lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsATeamMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), lead().managerId(),
				null, lead().jobRoleId(), lead().supplierName(), lead().roles(), lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsAJobRoleMismatch() {
		UUID otherJobRole = id(22);
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), lead().managerId(),
				lead().teamId(), otherJobRole, lead().supplierName(), lead().roles(), lead().onboardingState());
		UserImportSnapshot actual = new UserImportSnapshot(List.of(actor(), changed), teams(),
				List.of(new ImportJobRoleSnapshot(ENGINEER_ID, "Engineer"),
						new ImportJobRoleSnapshot(otherJobRole, "Other")));

		assertInvalid(proposal(), references(), actual);
	}

	@Test
	void rejectsASupplierMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), lead().managerId(),
				lead().teamId(), lead().jobRoleId(), "Different supplier", lead().roles(), lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsARolesMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), lead().managerId(),
				lead().teamId(), lead().jobRoleId(), lead().supplierName(), Set.of(USER, ADMIN),
				lead().onboardingState());

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsAnOnboardingStateMismatch() {
		ImportUserSnapshot changed = copy(lead(), lead().fullName(), lead().email(), lead().managerId(),
				lead().teamId(), lead().jobRoleId(), lead().supplierName(), lead().roles(), COMPLETE);

		assertInvalid(proposal(), references(), actual(actor(), changed));
	}

	@Test
	void rejectsAMissingMaterializedUser() {
		assertInvalid(proposal(), references(), actual(actor()));
	}

	@Test
	void rejectsAnUnexpectedMaterializedUser() {
		ImportUserSnapshot unexpected = new ImportUserSnapshot(id(3), "Unexpected", email("unexpected"), null,
				PLATFORM_ID, ENGINEER_ID, null, Set.of(USER), COMPLETE);

		assertInvalid(proposal(), references(), actual(actor(), lead(), unexpected));
	}

	@Test
	void rejectsAReportingCycleInTheFinalMaterializedOrganisation() {
		ProposedUser actor = proposedUser(ACTOR, null, "Actor", "actor", LEAD, Set.of(USER, ADMIN), COMPLETE);
		ProposedUser lead = proposedUser(LEAD, 2L, "Lead", "lead", ACTOR, Set.of(USER), PROFILE_PENDING);
		UserImportProposal proposal = proposal(List.of(actor, lead), List.of(lead));
		ImportUserSnapshot actualActor = copy(actor(), actor().fullName(), actor().email(), LEAD_ID,
				actor().teamId(), actor().jobRoleId(), actor().supplierName(), actor().roles(), actor().onboardingState());

		assertInvalid(proposal, references(), actual(actualActor, lead()));
	}

	@Test
	void rejectsAFinalMaterializedOrganisationWithoutAnAdministrator() {
		ProposedUser actor = proposedUser(ACTOR, null, "Actor", "actor", null, Set.of(USER), COMPLETE);
		ProposedUser lead = proposedUser(LEAD, 2L, "Lead", "lead", ACTOR, Set.of(USER), PROFILE_PENDING);
		UserImportProposal proposal = proposal(List.of(actor, lead), List.of(lead));
		ImportUserSnapshot actualActor = copy(actor(), actor().fullName(), actor().email(), actor().managerId(),
				actor().teamId(), actor().jobRoleId(), actor().supplierName(), Set.of(USER), actor().onboardingState());

		assertInvalid(proposal, references(), actual(actualActor, lead()));
	}

	@Test
	void defensivelyCopiesAndExposesImmutableReferenceMaps() {
		Map<UserImportReference, UUID> users = new HashMap<>(Map.of(LEAD, LEAD_ID));
		Map<TeamImportReference, UUID> teams = new HashMap<>(Map.of(PLATFORM, PLATFORM_ID));
		Map<JobRoleImportReference, UUID> jobRoles = new HashMap<>(Map.of(ENGINEER, ENGINEER_ID));
		AppliedUserImportReferences references = new AppliedUserImportReferences(users, teams, jobRoles);

		users.clear();
		teams.clear();
		jobRoles.clear();

		assertThat(references.requireUserId(LEAD)).isEqualTo(LEAD_ID);
		assertThat(references.requireTeamId(PLATFORM)).isEqualTo(PLATFORM_ID);
		assertThat(references.requireJobRoleId(ENGINEER)).isEqualTo(ENGINEER_ID);
		assertThatThrownBy(() -> references.users().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> references.teams().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> references.jobRoles().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void resolvesExistingReferencesFromTheirEmbeddedPersistentIdentifiers() {
		AppliedUserImportReferences references = new AppliedUserImportReferences(Map.of(), Map.of(), Map.of());

		assertThat(references.requireUserId(ACTOR)).isEqualTo(id(1));
		assertThat(references.requireTeamId(new TeamImportReference.Existing(id(12)))).isEqualTo(id(12));
		assertThat(references.requireJobRoleId(new JobRoleImportReference.Existing(id(23)))).isEqualTo(id(23));
	}

	@Test
	void rejectsAnUnresolvedProposedUserReferenceWithTheSanitizedMessage() {
		AppliedUserImportReferences references = new AppliedUserImportReferences(Map.of(), Map.of(PLATFORM, PLATFORM_ID),
				Map.of(ENGINEER, ENGINEER_ID));

		assertResolutionInvalid(() -> references.requireUserId(LEAD));
	}

	@Test
	void rejectsAnUnresolvedProposedTeamReferenceWithTheSanitizedMessage() {
		AppliedUserImportReferences references = new AppliedUserImportReferences(Map.of(LEAD, LEAD_ID), Map.of(),
				Map.of(ENGINEER, ENGINEER_ID));

		assertResolutionInvalid(() -> references.requireTeamId(PLATFORM));
	}

	@Test
	void rejectsAnUnresolvedProposedJobRoleReferenceWithTheSanitizedMessage() {
		AppliedUserImportReferences references = new AppliedUserImportReferences(Map.of(LEAD, LEAD_ID),
				Map.of(PLATFORM, PLATFORM_ID), Map.of());

		assertResolutionInvalid(() -> references.requireJobRoleId(ENGINEER));
	}

	@Test
	void rejectsNullReferencesDeterministicallyWithTheSanitizedMessage() {
		AppliedUserImportReferences references = references();

		assertResolutionInvalid(() -> references.requireUserId(null));
		assertResolutionInvalid(() -> references.requireTeamId(null));
		assertResolutionInvalid(() -> references.requireJobRoleId(null));
	}

	@Test
	void rejectsExistingReferencesWithoutPersistentIdentifiers() {
		AppliedUserImportReferences references = references();

		assertResolutionInvalid(() -> references.requireUserId(new UserImportReference.Existing(null)));
		assertResolutionInvalid(() -> references.requireTeamId(new TeamImportReference.Existing(null)));
		assertResolutionInvalid(() -> references.requireJobRoleId(new JobRoleImportReference.Existing(null)));
	}

	private void assertInvalid(UserImportProposal proposal, AppliedUserImportReferences references,
			UserImportSnapshot actual) {
		assertThatThrownBy(() -> validator.validate(proposal, references, actual))
				.isExactlyInstanceOf(InvalidUserImportProposalException.class)
				.hasMessage("User import proposal is invalid");
	}

	private static void assertResolutionInvalid(Runnable resolution) {
		assertThatThrownBy(resolution::run)
				.isExactlyInstanceOf(InvalidUserImportProposalException.class)
				.hasMessage("User import proposal is invalid");
	}

	private static UserImportProposal proposal() {
		ProposedUser actor = proposedUser(ACTOR, null, "Actor", "actor", null, Set.of(USER, ADMIN), COMPLETE);
		ProposedUser lead = proposedUser(LEAD, 2L, "Lead", "lead", ACTOR, Set.of(USER), PROFILE_PENDING);
		return proposal(List.of(actor, lead), List.of(lead));
	}

	private static UserImportProposal proposal(List<ProposedUser> users, List<ProposedUser> newUsers) {
		return new UserImportProposal(new ProposedOrganisation(users),
				List.of(new ProposedJobRole(ENGINEER, "Engineer", 2)),
				List.of(new ProposedTeam(PLATFORM, "Platform", "#123456", 2)),
				newUsers,
				List.of());
	}

	private static ProposedUser proposedUser(UserImportReference reference, Long sourceRecord, String fullName,
			String email, UserImportReference manager, Set<UserRole> roles, UserOnboardingState onboardingState) {
		return new ProposedUser(reference, sourceRecord, fullName, email(email), manager, PLATFORM, ENGINEER,
				reference.equals(ACTOR) ? "Acme" : null, roles, onboardingState);
	}

	private static AppliedUserImportReferences references() {
		return new AppliedUserImportReferences(Map.of(LEAD, LEAD_ID), Map.of(PLATFORM, PLATFORM_ID),
				Map.of(ENGINEER, ENGINEER_ID));
	}

	private static ImportUserSnapshot actor() {
		return new ImportUserSnapshot(id(1), "Actor", email("actor"), null, PLATFORM_ID, ENGINEER_ID, "Acme",
				Set.of(USER, ADMIN), COMPLETE);
	}

	private static ImportUserSnapshot lead() {
		return new ImportUserSnapshot(LEAD_ID, "Lead", email("lead"), id(1), PLATFORM_ID, ENGINEER_ID, null,
				Set.of(USER), PROFILE_PENDING);
	}

	private static ImportUserSnapshot copy(ImportUserSnapshot source, String fullName, EmailAddress email,
			UUID managerId, UUID teamId, UUID jobRoleId, String supplierName, Set<UserRole> roles,
			UserOnboardingState onboardingState) {
		return new ImportUserSnapshot(source.id(), fullName, email, managerId, teamId, jobRoleId, supplierName, roles,
				onboardingState);
	}

	private static UserImportSnapshot actual(ImportUserSnapshot... users) {
		return new UserImportSnapshot(List.of(users), teams(), jobRoles());
	}

	private static List<ImportTeamSnapshot> teams() {
		return List.of(new ImportTeamSnapshot(PLATFORM_ID, "Platform", "#123456"));
	}

	private static List<ImportJobRoleSnapshot> jobRoles() {
		return List.of(new ImportJobRoleSnapshot(ENGINEER_ID, "Engineer"));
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

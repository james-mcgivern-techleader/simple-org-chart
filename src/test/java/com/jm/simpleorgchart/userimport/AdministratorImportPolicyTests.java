package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.ADMINISTRATOR_REQUIRED;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;

class AdministratorImportPolicyTests {

	private final AdministratorImportPolicy policy = new AdministratorImportPolicy();

	@Test
	void rejectsActorDemotionEvenWhenAnotherAdministratorRemains() {
		assertThat(policy.validate(id(1), snapshot(user(1, true), user(2, true)),
				List.of(candidate(7, 1, false))))
				.containsExactly(issue(SELF_ADMIN_CHANGE_NOT_ALLOWED, 7L));
	}

	@Test
	void allowsActorReplacementRetainingAdministratorRole() {
		assertThat(policy.validate(id(1), snapshot(user(1, true)), List.of(candidate(2, 1, true)))).isEmpty();
	}

	@Test
	void allowsOtherAdministratorDemotionWhenUnchangedAdministratorRemains() {
		assertThat(policy.validate(id(1), snapshot(user(1, true), user(2, true)),
				List.of(candidate(2, 2, false)))).isEmpty();
	}

	@Test
	void overlaysEveryReplacementBeforeCheckingFinalAdministratorState() {
		assertThat(policy.validate(id(1), snapshot(user(1, false), user(2, true), user(3, true)),
				List.of(candidate(3, 3, false), candidate(2, 2, false))))
				.containsExactly(issue(ADMINISTRATOR_REQUIRED, null));
	}

	@Test
	void newAdministratorCountsWithoutChangingAnyCandidateRoles() {
		ResolvedImportCandidate demotion = candidate(2, 2, false);
		ResolvedImportCandidate newAdmin = candidate(3, null, true);
		List<ResolvedImportCandidate> candidates = List.of(demotion, newAdmin);
		assertThat(policy.validate(id(1), snapshot(user(1, false), user(2, true)), candidates)).isEmpty();
		assertThat(demotion.roles()).containsExactly(USER);
		assertThat(newAdmin.roles()).containsExactlyInAnyOrder(USER, ADMIN);
		assertThat(candidates).containsExactly(demotion, newAdmin);
	}

	@Test
	void selfDemotionPrecedesFinalAdministratorIssueAndBothAreSanitized() {
		assertThat(policy.validate(id(1), snapshot(user(1, true)), List.of(candidate(8, 1, false))))
				.containsExactly(issue(SELF_ADMIN_CHANGE_NOT_ALLOWED, 8L), issue(ADMINISTRATOR_REQUIRED, null));
	}

	@Test
	void noCandidatesPreservesSnapshotRolesAndStillRequiresAnAdministrator() {
		assertThat(policy.validate(id(1), snapshot(user(1, true)), List.of())).isEmpty();
		assertThat(policy.validate(id(1), snapshot(user(1, false)), List.of()))
				.containsExactly(issue(ADMINISTRATOR_REQUIRED, null));
	}

	private static UserImportIssue issue(UserImportIssueCode code, Long record) {
		return new UserImportIssue(code, UserImportIssuePhase.PROPOSED_STATE, record,
				record == null ? null : UserImportField.IS_ADMIN, null, code.message());
	}

	private static ResolvedImportCandidate candidate(long record, Integer existingId, boolean admin) {
		return new ResolvedImportCandidate(record, existingId == null ? null : id(existingId), "Candidate",
				EmailAddress.of("candidate" + record + "@example.com"), null, null,
				new JobRoleImportReference.Proposed("engineer"), null, roles(admin));
	}

	private static StoredPerson user(int value, boolean admin) {
		return new StoredPerson(id(value), "Stored", EmailAddress.of("user" + value + "@example.com"),
				null, null, null, null, roles(admin), UserOnboardingState.PROVISIONED);
	}

	private static Set<UserRole> roles(boolean admin) {
		return admin ? Set.of(USER, ADMIN) : Set.of(USER);
	}

	private static UserImportSnapshot snapshot(StoredPerson... users) {
		return ImportTestFixtures.snapshot(List.of(users), List.of(), List.of());
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}
}

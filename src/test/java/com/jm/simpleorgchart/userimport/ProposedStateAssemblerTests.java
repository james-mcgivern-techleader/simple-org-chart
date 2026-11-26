package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROVISIONED;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.MANAGER_NOT_FOUND;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.REPORTING_CYCLE;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.SELF_MANAGER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.PlannedPerson;

class ProposedStateAssemblerTests {

	private static final UUID TEAM_ID = id(101);
	private static final UUID JOB_ID = id(102);
	private final ProposedStateAssembler assembler = new ProposedStateAssembler();

	@Test
	void retainsEveryUnchangedDetailAndStoredRelationshipWithExistingIdentity() {
		StoredPerson boss = stored(1, null, COMPLETE);
		StoredPerson report = new StoredPerson(id(2), "Stored Name", email("stored"), id(1),
				TEAM_ID, JOB_ID, "Supplier", Set.of(USER, ADMIN), PROFILE_PENDING);

		ProposedOrganisation result = resolved(List.of(), snapshot(report, boss));

		assertThat(result.users()).containsExactly(
				new PlannedPerson(existing(1), null, "User 1", email("user1"), null, null, new JobRoleImportReference.Existing(JOB_ID), null, Set.of(USER), COMPLETE).person(),
				new PlannedPerson(existing(2), null, "Stored Name", email("stored"), existing(1), new TeamImportReference.Existing(TEAM_ID), new JobRoleImportReference.Existing(JOB_ID), "Supplier", Set.of(USER, ADMIN), PROFILE_PENDING).person());
	}

	@Test
	void replacesEveryEditableValueButRetainsIdentityAndOnboardingState() {
		StoredPerson old = new StoredPerson(id(2), "Old", email("user2"), id(1), TEAM_ID,
				JOB_ID, "Old Supplier", Set.of(USER, ADMIN), PROVISIONED);
		ResolvedImportCandidate replacement = new ResolvedImportCandidate(8, id(2), "New", email("user2"),
				null, null, new JobRoleImportReference.Proposed("architect"), null, Set.of(USER));

		ProposedOrganisation result = resolved(List.of(replacement), snapshot(old, stored(1, null, COMPLETE)));

		assertThat(result.findByReference(existing(2))).contains(new PlannedPerson(existing(2), 8L, "New", email("user2"), null, null, new JobRoleImportReference.Proposed("architect"), null, Set.of(USER), PROVISIONED).person());
	}

	@Test
	void createsPendingUsersWithNormalizedEmailIdentityAndAllResolvedValues() {
		ResolvedImportCandidate candidate = new ResolvedImportCandidate(7, null, "New Person",
				EmailAddress.of(" NEW@EXAMPLE.COM "), null, new TeamImportReference.Proposed("research"),
				new JobRoleImportReference.Proposed("scientist"), "Supplier", Set.of(USER, ADMIN));

		assertThat(resolved(List.of(candidate), snapshot()).users()).containsExactly(new PlannedPerson(proposed("new"), 7L, "New Person", email("new"), null, new TeamImportReference.Proposed("research"), new JobRoleImportReference.Proposed("scientist"), "Supplier", Set.of(USER, ADMIN), PROFILE_PENDING).person());
	}

	@Test
	void onlyRetainedProvisionedUsersMayLackJobRole() {
		StoredPerson retained = new StoredPerson(id(1), "User 1", email("user1"), null, null,
				null, null, Set.of(USER), PROVISIONED);
		assertThat(resolved(List.of(), snapshot(retained)).users().getFirst().position()).isNull();
		for (UserOnboardingState state : UserOnboardingState.values()) {
			assertThatThrownBy(() -> new PlannedPerson(existing(1), 2L, "Name", email("user1"), null, null, null, null, Set.of(USER), state).person()).isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> new PlannedPerson(proposed("new"), null, "Name", email("new"), null, null, null, null, Set.of(USER), PROVISIONED).person()).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PlannedPerson(existing(1), null, "Name", email("user1"), null, null, null, null, Set.of(USER), COMPLETE).person()).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void indexesAllFinalIdentitiesBeforeResolvingEarlierAndLaterCsvManagers() {
		List<ResolvedImportCandidate> candidates = List.of(
				candidate(8, 2, "user2", "newLater"),
				candidate(10, null, "newLater", "user1"),
				candidate(3, null, "newEarly", "user2"),
				candidate(12, 4, "user4", "newEarly"),
				candidate(14, null, "last", "user4"));
		ProposedOrganisation result = resolved(candidates, snapshot(stored(4, null, COMPLETE),
				stored(2, null, PROFILE_PENDING), stored(1, null, COMPLETE)));

		assertThat(result.users()).extracting(ProposedUser::reference)
				.containsExactly(existing(1), existing(2), existing(4), proposed("newEarly"),
						proposed("newLater"), proposed("last"));
		assertThat(result.findPosition(result.findByEmail(email("user2")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(proposed("newLater")));
		assertThat(result.findPosition(result.findByEmail(email("newLater")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(existing(1)));
		assertThat(result.findPosition(result.findByEmail(email("newEarly")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(existing(2)));
		assertThat(result.findPosition(result.findByEmail(email("user4")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(proposed("newEarly")));
		assertThat(result.findPosition(result.findByEmail(email("last")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(existing(4)));
		assertThat(result.findByEmail(email("user2")).orElseThrow().onboardingState()).isEqualTo(PROFILE_PENDING);
	}

	@Test
	void completeEmailIndexUsesReplacementValuesRatherThanStaleSnapshotValues() {
		ProposedOrganisation result = resolved(List.of(candidate(2, null, "report", "renamed"),
				candidate(3, 1, "renamed", null)), snapshot(stored(1, null, COMPLETE)));
		assertThat(result.findPosition(result.findByEmail(email("report")).orElseThrow().position()).orElseThrow().manager()).isEqualTo(ImportTestFixtures.positionRef(existing(1)));
		assertThat(result.findByEmail(email("user1"))).isEmpty();
		assertThat(result.findByReference(existing(99))).isEmpty();
	}

	@Test
	void blankManagerLeavesNewUserWithoutManager() {
		assertThat(resolved(List.of(candidate(2, null, "new", null)), snapshot()).positions().getFirst().manager()).isNull();
	}

	@Test
	void missingManagerRejectsWithTheSafelyAssembledPartialOrganisation() {
		ReportingResolution.Rejected result = rejectedResolution(
				List.of(candidate(2, null, "new", "missing")), snapshot());
		assertThat(result.issues())
				.containsExactly(issue(MANAGER_NOT_FOUND, 2L));
		assertThat(result.organisation().positions().getFirst().manager()).isNull();
	}

	@Test
	void directSelfManagerProducesOnlySelfManagerIssueForNewAndExistingUsers() {
		assertThat(rejected(List.of(candidate(4, 1, "user1", "USER1"),
				candidate(2, null, "new", "NEW")), snapshot(stored(1, null, COMPLETE))))
				.containsExactly(issue(SELF_MANAGER, 2L), issue(SELF_MANAGER, 4L));
	}

	@Test
	void aggregatesIndependentManagerIssuesInRecordOrder() {
		assertThat(rejected(List.of(candidate(9, null, "c", "missing2"),
				candidate(5, null, "b", "b"), candidate(3, null, "a", "missing1")), snapshot()))
				.containsExactly(issue(MANAGER_NOT_FOUND, 3L), issue(SELF_MANAGER, 5L),
						issue(MANAGER_NOT_FOUND, 9L));
	}

	@Test
	void deepAcyclicSnapshotChainDoesNotRequireRecursiveTraversal() {
		List<StoredPerson> users = new ArrayList<>();
		for (int index = 1; index <= 20_000; index++) {
			users.add(stored(index, index == 20_000 ? null : index + 1, COMPLETE));
		}
		ProposedOrganisation result = resolved(List.of(candidate(2, null, "new", "user1")),
				snapshot(users.toArray(StoredPerson[]::new)));
		assertThat(result.users()).hasSize(20_001);
		assertThat(result.positions().getLast().manager()).isEqualTo(ImportTestFixtures.positionRef(existing(1)));
	}

	@Test
	void twoUserCsvCycleProducesExactlyOneSanitizedIssueAtLowestCycleRecord() {
		assertThat(rejected(List.of(candidate(9, null, "a", "b"), candidate(4, null, "b", "a")), snapshot()))
				.containsExactly(issue(REPORTING_CYCLE, 4L));
	}

	@Test
	void longerCsvCycleExcludesLowerRecordIncomingTailFromIssueAnchor() {
		assertThat(rejected(List.of(candidate(2, null, "tail", "a"), candidate(8, null, "a", "b"),
				candidate(5, null, "b", "c"), candidate(7, null, "c", "a")), snapshot()))
				.containsExactly(issue(REPORTING_CYCLE, 5L));
	}

	@Test
	void rejectsCycleCrossingNewReplacedAndUnchangedUsers() {
		assertThat(rejected(List.of(candidate(8, 1, "user1", "new"), candidate(3, null, "new", "user2")),
				snapshot(stored(2, 1, COMPLETE), stored(1, null, COMPLETE))))
				.containsExactly(issue(REPORTING_CYCLE, 3L));
	}

	@Test
	void unchangedCyclesHaveProposalLevelIssuesAndIndependentCyclesAreSorted() {
		List<ResolvedImportCandidate> candidates = List.of(candidate(10, null, "a", "b"),
				candidate(8, null, "b", "a"), candidate(5, null, "c", "d"), candidate(3, null, "d", "c"));
		assertThat(rejected(candidates, snapshot(stored(2, 1, COMPLETE), stored(1, 2, COMPLETE),
				stored(3, 3, COMPLETE))))
				.containsExactly(issue(REPORTING_CYCLE, null), issue(REPORTING_CYCLE, null),
						issue(REPORTING_CYCLE, 3L), issue(REPORTING_CYCLE, 8L));
	}

	@Test
	void cyclesAndIndependentLookupErrorsAreAllReported() {
		assertThat(rejected(List.of(candidate(2, null, "a", "missing"), candidate(5, null, "b", "c"),
				candidate(4, null, "c", "b"), candidate(7, null, "d", "d")), snapshot()))
				.containsExactly(issue(MANAGER_NOT_FOUND, 2L), issue(REPORTING_CYCLE, 4L), issue(SELF_MANAGER, 7L));
	}

	@Test
	void inputOrderDoesNotAffectOutputOrMutateInputs() {
		List<ResolvedImportCandidate> candidates = new ArrayList<>(List.of(candidate(8, null, "b", null),
				candidate(2, null, "a", "b")));
		StoredPerson first = stored(1, null, COMPLETE);
		StoredPerson second = stored(2, 1, COMPLETE);
		UserImportSnapshot snapshot = snapshot(second, first);
		ResolvedImportCatalogues catalogues = catalogues(candidates);
		ProposedOrganisation result = ((ReportingResolution.Resolved) assembler.assemble(catalogues, snapshot)).organisation();
		ProposedOrganisation reordered = resolved(candidates.reversed(), snapshot(first, second));
		assertThat(result.users()).isEqualTo(reordered.users());
		assertThat(catalogues.candidates()).containsExactlyElementsOf(candidates);
		assertThat(snapshot.users()).containsExactly(second.person(), first.person());
		assertThat(candidates).extracting(ResolvedImportCandidate::recordNumber).containsExactly(8L, 2L);
	}

	@Test
	void outputUserRolesListsAndIndexesAreDefensivelyImmutable() {
		Set<UserRole> roles = new HashSet<>(Set.of(USER));
		ProposedUser user = new PlannedPerson(proposed("new"), 2L, "New", email("new"), null, null, new JobRoleImportReference.Proposed("engineer"), null, roles, PROFILE_PENDING).person();
		List<ProposedUser> users = new ArrayList<>(List.of(user));
		ProposedOrganisation organisation = new ProposedOrganisation(users, List.of());
		roles.add(ADMIN);
		users.clear();
		assertThat(organisation.users()).containsExactly(user);
		assertThat(organisation.findByEmail(email("new"))).contains(user);
		assertThat(organisation.findByReference(proposed("new"))).contains(user);
		assertThat(user.roles()).containsExactly(USER);
		assertThatThrownBy(() -> user.roles().add(ADMIN)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> organisation.users().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectedIssuesAreSortedDefensiveImmutableCopies() {
		List<UserImportIssue> issues = new ArrayList<>(List.of(issue(SELF_MANAGER, 5L), issue(MANAGER_NOT_FOUND, 2L)));
		ReportingResolution.Rejected result = new ReportingResolution.Rejected(new ProposedOrganisation(List.of(), List.of()), issues);
		issues.clear();
		assertThat(result.issues()).containsExactly(issue(MANAGER_NOT_FOUND, 2L), issue(SELF_MANAGER, 5L));
		assertThatThrownBy(() -> result.issues().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private ProposedOrganisation resolved(List<ResolvedImportCandidate> candidates, UserImportSnapshot snapshot) {
		ReportingResolution result = assembler.assemble(catalogues(candidates), snapshot);
		assertThat(result).isInstanceOf(ReportingResolution.Resolved.class);
		return ((ReportingResolution.Resolved) result).organisation();
	}

	private List<UserImportIssue> rejected(List<ResolvedImportCandidate> candidates, UserImportSnapshot snapshot) {
		return rejectedResolution(candidates, snapshot).issues();
	}

	private ReportingResolution.Rejected rejectedResolution(
			List<ResolvedImportCandidate> candidates, UserImportSnapshot snapshot) {
		ReportingResolution result = assembler.assemble(catalogues(candidates), snapshot);
		assertThat(result).isInstanceOf(ReportingResolution.Rejected.class);
		return (ReportingResolution.Rejected) result;
	}

	private static UserImportIssue issue(UserImportIssueCode code, Long record) {
		return new UserImportIssue(code, UserImportIssuePhase.PROPOSED_STATE, record,
				record == null ? null : UserImportField.MANAGER_EMAIL, null, code.message());
	}

	private static ResolvedImportCatalogues catalogues(List<ResolvedImportCandidate> candidates) {
		return new ResolvedImportCatalogues(candidates, List.of(), List.of());
	}

	private static ResolvedImportCandidate candidate(long record, Integer existingId, String name, String manager) {
		return new ResolvedImportCandidate(record, existingId == null ? null : id(existingId), name,
				email(name), manager == null ? null : email(manager), null,
				new JobRoleImportReference.Existing(JOB_ID), null, Set.of(USER));
	}

	private static StoredPerson stored(int userId, Integer managerId, UserOnboardingState state) {
		return new StoredPerson(id(userId), "User " + userId, email("user" + userId),
				managerId == null ? null : id(managerId), null, JOB_ID, null, Set.of(USER), state);
	}

	private static UserImportSnapshot snapshot(StoredPerson... users) {
		return ImportTestFixtures.snapshot(List.of(users), List.of(new ImportTeamSnapshot(TEAM_ID, "Team", "#ffffff")),
				List.of(new ImportJobRoleSnapshot(JOB_ID, "Engineer")));
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}

	private static EmailAddress email(String local) {
		return EmailAddress.of(local + "@example.com");
	}

	private static UserImportReference.Existing existing(int value) {
		return new UserImportReference.Existing(id(value));
	}

	private static UserImportReference.Proposed proposed(String local) {
		return new UserImportReference.Proposed(email(local));
	}
}

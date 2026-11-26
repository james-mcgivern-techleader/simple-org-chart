package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE;
import static com.jm.simpleorgchart.user.UserOnboardingState.PROFILE_PENDING;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.ERROR;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.REPLACE;
import static com.jm.simpleorgchart.userimport.ExistingEmailStrategy.SKIP;
import static com.jm.simpleorgchart.userimport.UserImportField.EMAIL;
import static com.jm.simpleorgchart.userimport.UserImportField.FULL_NAME;
import static com.jm.simpleorgchart.userimport.UserImportField.IS_ADMIN;
import static com.jm.simpleorgchart.userimport.UserImportField.MANAGER_EMAIL;
import static com.jm.simpleorgchart.userimport.UserImportIssueCode.*;
import static com.jm.simpleorgchart.userimport.UserImportIssuePhase.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.StoredPerson;
import com.jm.simpleorgchart.userimport.ImportTestFixtures.PlannedPerson;

class UserImportEngineTests {

	private static final String HEADER = "Name,Email,Job,Manager,Team,Supplier,Admin\n";
	private static final String FIXED_HEADER = "Name,Email,Job,Manager,Team,Supplier\n";
	private static final UserImportMappings MAPPINGS = new UserImportMappings(
			"{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", "Admin");
	private static final UserImportMappings FIXED_TRUE_MAPPINGS = new UserImportMappings(
			"{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", null, true);
	private static final UserImportMappings FIXED_FALSE_MAPPINGS = new UserImportMappings(
			"{Name}", "{Email}", "{Job}", "{Manager}", "{Team}", "{Supplier}", null, false);
	private static final UUID ACTOR = id(1);
	private static final JobRoleImportReference.Existing ENGINEER = new JobRoleImportReference.Existing(id(101));

	@Test
	void parsesRequestsUsingTheirConfiguredFirstRowMode() {
		UserImportMappings literals = new UserImportMappings(
				"Ada", "ada@example.com", "Engineer", null, null, null, "missing");
		UserImportRequest request = new UserImportRequest(
				"value\n".getBytes(StandardCharsets.UTF_8), FirstRow.DATA, literals, ERROR, ACTOR, snapshot());

		assertThat(rejected(request)).allSatisfy(issue -> assertThat(issue.phase()).isEqualTo(MAPPING));
	}

	@Test
	void dataModeUsesPositionalMappingsAndReportsTheAdminSourceColumn() {
		UserImportMappings positional = new UserImportMappings(
				"#{1}", "#{2}", "#{3}", "#{4}", "#{5}", "#{6}", "#{7}");
		UserImportRequest valid = new UserImportRequest(
				"Ada,ada@example.com,Engineer,,,,false\n".getBytes(StandardCharsets.UTF_8), FirstRow.DATA,
				positional, ERROR, ACTOR, snapshot());
		UserImportRequest invalid = new UserImportRequest(
				"Ada,ada@example.com,Engineer,,,,maybe\n".getBytes(StandardCharsets.UTF_8), FirstRow.DATA,
				positional, ERROR, ACTOR, snapshot());

		assertThat(accepted(valid).newUsers()).singleElement().satisfies(user -> {
			assertThat(user.sourceRecord()).isEqualTo(1L);
			assertThat(user.fullName()).isEqualTo("Ada");
		});
		assertThat(rejected(invalid)).containsExactly(
				new UserImportIssue(INVALID_BOOLEAN, ROW, 1L, IS_ADMIN, null, 7, INVALID_BOOLEAN.message()));
	}

	@Test
	void acceptsMappedTemplatesForwardManagerAndFirstApplicableCatalogueSpelling() {
		String csv = "First,Last,Login,Role,Manager,Team,Supplier,Admin\n"
				+ "Ada,Lovelace,ADA, Scientist ,grace@example.com, Research ,Acme,false\n"
				+ "Grace,Hopper,grace,SCIENTIST,actor@example.com,RESEARCH,,true\n"
				+ "Alan,Turing,alan, scientist ,grace@example.com, Platform ,,false\n"
				+ "Katherine,Johnson,katherine,Mathematician,alan@example.com,platform,,false\n";
		UserImportMappings mappings = new UserImportMappings("{First} {Last}", "{Login}@example.com",
				"{Role}", "{Manager}", "{Team}", "{Supplier}", "Admin");
		UserImportProposal proposal = accepted(request(csv, mappings, ERROR, snapshot()));
		JobRoleImportReference.Proposed scientist = new JobRoleImportReference.Proposed("scientist");
		JobRoleImportReference.Proposed mathematician = new JobRoleImportReference.Proposed("mathematician");
		TeamImportReference.Proposed research = new TeamImportReference.Proposed("research");
		TeamImportReference.Proposed platform = new TeamImportReference.Proposed("platform");
		ProposedUser ada = new PlannedPerson(proposed("ada"), 2L, "Ada Lovelace", email("ada"), proposed("grace"), research, scientist, "Acme", Set.of(USER), PROFILE_PENDING).person();
		ProposedUser grace = new PlannedPerson(proposed("grace"), 3L, "Grace Hopper", email("grace"), existing(1), research, scientist, null, Set.of(USER, ADMIN), PROFILE_PENDING).person();
		ProposedUser alan = new PlannedPerson(proposed("alan"), 4L, "Alan Turing", email("alan"), proposed("grace"), platform, scientist, null, Set.of(USER), PROFILE_PENDING).person();
		ProposedUser katherine = new PlannedPerson(proposed("katherine"), 5L, "Katherine Johnson", email("katherine"), proposed("alan"), platform, mathematician, null, Set.of(USER), PROFILE_PENDING).person();
		assertThat(proposal.organisation().users()).containsExactly(retainedActor(), ada, grace, alan, katherine);
		assertThat(proposal.newUsers()).containsExactly(ada, grace, alan, katherine);
		assertThat(proposal.replacements()).isEmpty();
		assertThat(proposal.newJobRoles()).containsExactly(new ProposedJobRole(scientist, "Scientist", 2),
				new ProposedJobRole(mathematician, "Mathematician", 5));
		assertThat(proposal.newTeams()).containsExactly(new ProposedTeam(research, "Research", "#ffffff", 2),
				new ProposedTeam(platform, "Platform", "#ffffff", 4));
	}

	@Test
	void fixedTrueCreatesAdministratorsForEveryApplicableRow() {
		UserImportProposal proposal = accepted(request(FIXED_HEADER
				+ "Ada,ada@example.com,Engineer,,,\n"
				+ "Grace,grace@example.com,Engineer,,,\n", FIXED_TRUE_MAPPINGS, ERROR, snapshot()));

		assertThat(proposal.newUsers()).hasSize(2).allSatisfy(user ->
				assertThat(user.roles()).containsExactlyInAnyOrder(USER, ADMIN));
	}

	@Test
	void replaceDerivesOnlyChangedUsersInSourceOrderFromCompleteResolvedOrganisation() {
		UserImportSnapshot snapshot = snapshot(stored(2, "other", true), stored(3, "third", false));
		UserImportProposal proposal = accepted(request(HEADER
				+ "Third Changed,third@example.com,Engineer,new@example.com,,,false\n"
				+ "New,new@example.com,Engineer,actor@example.com,,,false\n"
				+ "Other Changed,other@example.com,Engineer,third@example.com,,,false\n", MAPPINGS, REPLACE, snapshot));
		ProposedUser third = new PlannedPerson(existing(3), 2L, "Third Changed", email("third"), proposed("new"), null, ENGINEER, null, Set.of(USER), COMPLETE).person();
		ProposedUser added = new PlannedPerson(proposed("new"), 3L, "New", email("new"), existing(1), null, ENGINEER, null, Set.of(USER), PROFILE_PENDING).person();
		ProposedUser other = new PlannedPerson(existing(2), 4L, "Other Changed", email("other"), existing(3), null, ENGINEER, null, Set.of(USER), COMPLETE).person();
		assertThat(proposal.organisation().users()).containsExactly(retainedActor(), other, third, added);
		assertThat(proposal.newUsers()).containsExactly(added);
		assertThat(proposal.replacements()).containsExactly(third, other);
		assertThat(proposal.newTeams()).isEmpty();
		assertThat(proposal.newJobRoles()).isEmpty();
		assertThat(proposal.replacements().getFirst()).isSameAs(proposal.organisation().users().get(2));
		assertThat(proposal.newUsers().getFirst()).isSameAs(proposal.organisation().users().getLast());
	}

	@Test
	void skipPreservesAdministratorAndExcludesSkippedCatalogueNamesAndInvalidFields() {
		UserImportProposal proposal = accepted(request(HEADER
				+ ",actor@example.com,Discarded,not-an-email,Discarded,,false\n"
				+ "New,new@example.com,Engineer,actor@example.com,,,false\n", MAPPINGS, SKIP, snapshot()));
		ProposedUser added = new PlannedPerson(proposed("new"), 3L, "New", email("new"), existing(1), null, ENGINEER, null, Set.of(USER), PROFILE_PENDING).person();
		assertThat(proposal.organisation().users()).containsExactly(retainedActor(), added);
		assertThat(proposal.newUsers()).containsExactly(added);
		assertThat(proposal.replacements()).isEmpty();
		assertThat(proposal.newTeams()).isEmpty();
		assertThat(proposal.newJobRoles()).isEmpty();
	}

	@Test
	void fileRejectionStopsBeforeInvalidMappingsAndMissingAdministrator() {
		UserImportMappings invalid = new UserImportMappings(null, null, null, null, null, null, null);
		assertThat(rejected(request("Name,Name\na,b\n", invalid, ERROR, noAdminSnapshot())))
				.containsExactly(issue(DUPLICATE_HEADER, FILE, 1L, null));
	}

	@Test
	void mappingRejectionStopsBeforeRowsAndAdministratorPolicy() {
		UserImportMappings invalid = new UserImportMappings(null, "{Email}", "{Job}", null, null, null, "Admin");
		assertThat(rejected(request(HEADER + ",bad,,,,,maybe\n", invalid, ERROR, noAdminSnapshot())))
				.containsExactly(issue(MISSING_MAPPING, MAPPING, null, FULL_NAME));
	}

	@Test
	void errorStrategyRejectsExistingEmailAtRowBoundary() {
		assertThat(rejected(request(HEADER + "Actor,actor@example.com,Engineer,,,,false\n", MAPPINGS, ERROR, snapshot())))
				.containsExactly(issue(EXISTING_EMAIL_CONFLICT, ROW, 2L, EMAIL));
	}

	@Test
	void rejectsUnresolvedReportingState() {
		assertThat(rejected(request(HEADER + "New,new@example.com,Engineer,missing@example.com,,,false\n",
				MAPPINGS, ERROR, snapshot())))
				.containsExactly(issue(MANAGER_NOT_FOUND, PROPOSED_STATE, 2L, MANAGER_EMAIL));
	}

	@Test
	void rejectsSelfDemotionEvenWithAnotherAdministrator() {
		assertThat(rejected(request(HEADER + "Actor,actor@example.com,Engineer,,,,false\n", MAPPINGS, REPLACE,
				snapshot(stored(2, "other", true)))))
				.containsExactly(issue(SELF_ADMIN_CHANGE_NOT_ALLOWED, PROPOSED_STATE, 2L, IS_ADMIN));
	}

	@Test
	void fixedFalseStillRejectsActingAdministratorSelfDemotion() {
		assertThat(rejected(request(FIXED_HEADER + "Actor,actor@example.com,Engineer,,,\n",
				FIXED_FALSE_MAPPINGS, REPLACE, snapshot(stored(2, "other", true)))))
				.containsExactly(issue(SELF_ADMIN_CHANGE_NOT_ALLOWED, PROPOSED_STATE, 2L, IS_ADMIN));
	}

	@Test
	void aggregatesIndependentRowReportingAndAdministratorIssuesInCanonicalOrder() {
		UserImportRequest request = request(HEADER
				+ ",bad,Engineer,,,,maybe\n"
				+ "Actor,actor@example.com,Engineer,missing@example.com,,,false\n"
				+ ",also-bad,Engineer,,,,false\n", MAPPINGS, REPLACE, snapshot());
		assertThat(rejected(request)).containsExactly(
				issue(REQUIRED_VALUE, ROW, 2L, FULL_NAME),
				issue(INVALID_EMAIL, ROW, 2L, EMAIL),
				new UserImportIssue(INVALID_BOOLEAN, ROW, 2L, IS_ADMIN, "Admin", INVALID_BOOLEAN.message()),
				issue(REQUIRED_VALUE, ROW, 4L, FULL_NAME),
				issue(INVALID_EMAIL, ROW, 4L, EMAIL),
				issue(ADMINISTRATOR_REQUIRED, PROPOSED_STATE, null, null),
				issue(MANAGER_NOT_FOUND, PROPOSED_STATE, 3L, MANAGER_EMAIL),
				issue(SELF_ADMIN_CHANGE_NOT_ALLOWED, PROPOSED_STATE, 3L, IS_ADMIN));
		assertThat(new UserImportEngine().evaluate(request)).isEqualTo(new UserImportEngine().evaluate(request));
	}

	@Test
	void invalidAdminRowCannotSupplyAdministratorOrDemoteAnExistingOne() {
		assertThat(rejected(request(HEADER + ",new@example.com,Engineer,,,,true\n", MAPPINGS, ERROR, noAdminSnapshot())))
				.containsExactly(issue(REQUIRED_VALUE, ROW, 2L, FULL_NAME),
						issue(ADMINISTRATOR_REQUIRED, PROPOSED_STATE, null, null));
		assertThat(rejected(request(HEADER + ",actor@example.com,Engineer,,,,false\n", MAPPINGS, REPLACE, snapshot())))
				.containsExactly(issue(REQUIRED_VALUE, ROW, 2L, FULL_NAME));
	}

	@Test
	void repeatedAndReorderedSemanticRequestsHaveEqualResultsWithoutMutatingInputs() {
		Set<UserRole> roles = new HashSet<>(Set.of(USER, ADMIN));
		List<StoredPerson> users = new ArrayList<>(List.of(stored(3, "third", false),
				new StoredPerson(ACTOR, "Actor", email("actor"), null, null, id(101), null, roles, COMPLETE),
				stored(2, "other", false)));
		List<ImportTeamSnapshot> teams = new ArrayList<>(List.of(new ImportTeamSnapshot(id(201), "One", "#123456"),
				new ImportTeamSnapshot(id(202), "Two", "#abcdef")));
		List<ImportJobRoleSnapshot> jobs = new ArrayList<>(List.of(new ImportJobRoleSnapshot(id(102), "Designer"),
				new ImportJobRoleSnapshot(id(101), "Engineer")));
		UserImportSnapshot snapshot = ImportTestFixtures.snapshot(users, teams, jobs);
		byte[] bytes = (HEADER + "Third,third@example.com,Scientist,,Research,,false\n"
				+ "New,new@example.com,Architect,,Platform,,false\n"
				+ "Other,other@example.com,Engineer,,,,false\n").getBytes(StandardCharsets.UTF_8);
		byte[] before = bytes.clone();
		UserImportRequest request = new UserImportRequest(bytes, MAPPINGS, REPLACE, ACTOR, snapshot);
		UserImportRequest equalRequest = new UserImportRequest(bytes.clone(), MAPPINGS, REPLACE, ACTOR, snapshot);
		UserImportRequest reordered = new UserImportRequest(bytes, MAPPINGS, REPLACE, ACTOR,
				ImportTestFixtures.snapshot(users.reversed(), teams.reversed(), jobs.reversed()));
		ImportEvaluation result = new UserImportEngine().evaluate(request);
		assertThat(result).isInstanceOf(ImportEvaluation.Accepted.class)
				.isEqualTo(new UserImportEngine().evaluate(request))
				.isEqualTo(new UserImportEngine().evaluate(equalRequest))
				.isEqualTo(new UserImportEngine().evaluate(reordered));
		assertThat(result.hashCode()).isEqualTo(new UserImportEngine().evaluate(equalRequest).hashCode());
		assertThat(request).isEqualTo(equalRequest);
		assertThat(bytes).containsExactly(before);
		assertThat(request.csvBytes()).containsExactly(before);
		assertThat(request.mappings()).isEqualTo(MAPPINGS);
		assertThat(snapshot.users()).containsExactlyElementsOf(users.stream().map(StoredPerson::person).toList());
		assertThat(snapshot.teams()).containsExactlyElementsOf(teams);
		assertThat(snapshot.jobRoles()).containsExactlyElementsOf(jobs);
		assertThat(roles).containsExactlyInAnyOrder(USER, ADMIN);
		assertThat(snapshot.users().get(1).roles()).containsExactlyInAnyOrder(USER, ADMIN);
	}

	@Test
	void proposalDefensivelyCopiesEveryWriteList() {
		UserImportProposal result = accepted(request(HEADER + "New,new@example.com,Scientist,,Research,,false\n"
				+ "Actor,actor@example.com,Engineer,,,,true\n", MAPPINGS, REPLACE, snapshot()));
		List<ProposedJobRole> jobs = new ArrayList<>(result.newJobRoles());
		List<ProposedTeam> teams = new ArrayList<>(result.newTeams());
		List<ProposedUser> added = new ArrayList<>(result.newUsers());
		List<ProposedUser> replacements = new ArrayList<>(result.replacements());
		UserImportProposal copy = new UserImportProposal(result.organisation(), jobs, teams, added, replacements);
		jobs.clear();
		teams.clear();
		added.clear();
		replacements.clear();
		assertThat(copy).isEqualTo(result);
		assertThatThrownBy(() -> copy.newJobRoles().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copy.newTeams().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copy.newUsers().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> copy.replacements().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectionCopiesSortsByEveryKeyAndRequiresIssues() {
		UserImportIssue first = issue(EMPTY_FILE, FILE, null, null);
		UserImportIssue second = issue(REQUIRED_VALUE, ROW, 2L, FULL_NAME);
		UserImportIssue third = issue(REQUIRED_VALUE, ROW, 2L, EMAIL);
		UserImportIssue fourth = issue(INVALID_EMAIL, ROW, 2L, EMAIL);
		UserImportIssue fifth = issue(REQUIRED_VALUE, ROW, 3L, FULL_NAME);
		List<UserImportIssue> issues = new ArrayList<>(List.of(fifth, fourth, third, second, first));
		ImportEvaluation.Rejected result = new ImportEvaluation.Rejected(issues);
		issues.clear();
		assertThat(result.issues()).containsExactly(first, second, third, fourth, fifth);
		assertThatThrownBy(() -> result.issues().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> new ImportEvaluation.Rejected(List.of())).isInstanceOf(IllegalArgumentException.class);
	}

	private static UserImportProposal accepted(UserImportRequest request) {
		ImportEvaluation result = new UserImportEngine().evaluate(request);
		assertThat(result).isInstanceOf(ImportEvaluation.Accepted.class);
		return ((ImportEvaluation.Accepted) result).proposal();
	}

	private static List<UserImportIssue> rejected(UserImportRequest request) {
		ImportEvaluation result = new UserImportEngine().evaluate(request);
		assertThat(result).isInstanceOf(ImportEvaluation.Rejected.class);
		return ((ImportEvaluation.Rejected) result).issues();
	}

	private static UserImportRequest request(String csv, UserImportMappings mappings, ExistingEmailStrategy strategy,
			UserImportSnapshot snapshot) {
		return new UserImportRequest(csv.getBytes(StandardCharsets.UTF_8), mappings, strategy, ACTOR, snapshot);
	}

	private static UserImportSnapshot snapshot(StoredPerson... others) {
		List<StoredPerson> users = new ArrayList<>(List.of(others));
		users.add(new StoredPerson(ACTOR, "Actor", email("actor"), null, null, id(101), null,
				Set.of(USER, ADMIN), COMPLETE));
		return ImportTestFixtures.snapshot(users, List.of(), List.of(new ImportJobRoleSnapshot(id(101), "Engineer")));
	}

	private static UserImportSnapshot noAdminSnapshot() {
		return ImportTestFixtures.snapshot(List.of(stored(1, "actor", false)), List.of(),
				List.of(new ImportJobRoleSnapshot(id(101), "Engineer")));
	}

	private static StoredPerson stored(int value, String local, boolean admin) {
		return new StoredPerson(id(value), "Stored " + value, email(local), null, null, id(101), null,
				admin ? Set.of(USER, ADMIN) : Set.of(USER), COMPLETE);
	}

	private static ProposedUser retainedActor() {
		return new PlannedPerson(existing(1), null, "Actor", email("actor"), null, null, ENGINEER, null, Set.of(USER, ADMIN), COMPLETE).person();
	}

	private static UserImportIssue issue(UserImportIssueCode code, UserImportIssuePhase phase, Long record,
			UserImportField field) {
		return new UserImportIssue(code, phase, record, field, null, code.message());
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

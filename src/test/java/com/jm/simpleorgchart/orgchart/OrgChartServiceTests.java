package com.jm.simpleorgchart.orgchart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@ExtendWith(MockitoExtension.class)
class OrgChartServiceTests {

	@Mock
	private UserService userService;

	@Mock
	private TeamService teamService;

	@Mock
	private JobRoleService jobRoleService;

	private OrgChartService service;

	@BeforeEach
	void setUp() {
		service = new OrgChartService(userService, teamService, jobRoleService);
	}

	@Test
	void buildsAnEnrichedForestFromOneInMemoryLoadPerCatalogue() {
		Team engineering = Team.create("Engineering", "#123abc");
		JobRole director = JobRole.create("Director");
		JobRole engineer = JobRole.create("Engineer");
		User firstRoot = user("First Root", "first-root@example.com", null, engineering.getId(), director,
				Set.of(UserRole.USER, UserRole.ADMIN));
		User firstReport = user("First Report", "first-report@example.com", firstRoot.getId(),
				engineering.getId(), engineer, Set.of(UserRole.USER));
		User nestedReport = user("Nested Report", "nested-report@example.com", firstReport.getId(),
				UUID.randomUUID(), null, Set.of(UserRole.USER));
		User secondRoot = user("Second Root", "second-root@example.com", null, null, null,
				Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(firstRoot, firstReport, nestedReport, secondRoot));
		when(teamService.list()).thenReturn(List.of(engineering));
		when(jobRoleService.list()).thenReturn(List.of(director, engineer));

		List<OrgChartNode> forest = service.getOrgChart();

		assertThat(forest).hasSize(2);
		OrgChartNode first = forest.getFirst();
		assertThat(first.user()).isSameAs(firstRoot);
		assertThat(first.team()).isSameAs(engineering);
		assertThat(first.jobRole()).isSameAs(director);
		assertThat(first.reports()).hasSize(1);
		OrgChartNode report = first.reports().getFirst();
		assertThat(report.user()).isSameAs(firstReport);
		assertThat(report.team()).isSameAs(engineering);
		assertThat(report.jobRole()).isSameAs(engineer);
		assertThat(report.reports()).hasSize(1);
		OrgChartNode nested = report.reports().getFirst();
		assertThat(nested.user().getEmail()).isEqualTo(EmailAddress.of("nested-report@example.com"));
		assertThat(nested.user().getManagerId()).isEqualTo(firstReport.getId());
		assertThat(nested.team()).isNull();
		assertThat(nested.jobRole()).isNull();
		assertThat(nested.reports()).isEmpty();
		assertThat(forest.get(1).user()).isSameAs(secondRoot);
		assertThat(forest.get(1).team()).isNull();
		assertThat(forest.get(1).jobRole()).isNull();
		assertThat(forest.get(1).user().getRoles()).containsExactly(UserRole.USER);
		verify(userService, times(1)).list();
		verify(teamService, times(1)).list();
		verify(jobRoleService, times(1)).list();
	}

	@Test
	void buildsDefaultForestWithOnlyRootsAndTheirDirectReports() {
		Team engineering = Team.create("Engineering", "#123abc");
		JobRole director = JobRole.create("Director");
		User root = user("Root", "root@example.com", null, engineering.getId(), director, Set.of(UserRole.USER));
		User directReport = user("Direct", "direct@example.com", root.getId(), null, null, Set.of(UserRole.USER));
		User grandchild = user("Grandchild", "grandchild@example.com", directReport.getId(), null, null,
				Set.of(UserRole.USER));
		when(userService.findUsersWithoutManager()).thenReturn(List.of(root));
		when(userService.findUsersByManagerId(root.getId())).thenReturn(List.of(directReport));
		when(userService.countReportsByManagerIds(Set.of(root.getId(), directReport.getId())))
				.thenReturn(Map.of(root.getId(), 1L, directReport.getId(), 1L));
		when(teamService.list()).thenReturn(List.of(engineering));
		when(jobRoleService.list()).thenReturn(List.of(director));

		List<OrgChartNode> forest = service.getDefaultOrgChart();

		assertThat(forest).hasSize(1);
		assertThat(forest.getFirst().user()).isSameAs(root);
		assertThat(forest.getFirst().reportCount()).isEqualTo(1);
		assertThat(forest.getFirst().reports()).hasSize(1);
		OrgChartNode child = forest.getFirst().reports().getFirst();
		assertThat(child.user()).isSameAs(directReport);
		assertThat(child.reportCount()).isEqualTo(1);
		assertThat(child.reports()).isEmpty();
		assertThat(child.user()).isNotSameAs(grandchild);
	}

	@Test
	void findsEnrichedDirectReportsWithCountsButWithoutEmbeddedChildren() {
		Team engineering = Team.create("Engineering", "#123abc");
		JobRole engineer = JobRole.create("Engineer");
		User manager = user("Manager", "manager@example.com", null, null, null, Set.of(UserRole.USER));
		User report = user("Report", "report@example.com", manager.getId(), engineering.getId(), engineer,
				Set.of(UserRole.USER));
		when(userService.findUsersByManagerId(manager.getId())).thenReturn(List.of(report));
		when(userService.countReportsByManagerIds(Set.of(report.getId()))).thenReturn(Map.of(report.getId(), 2L));
		when(teamService.list()).thenReturn(List.of(engineering));
		when(jobRoleService.list()).thenReturn(List.of(engineer));

		List<OrgChartNode> reports = service.findUsersByManagerId(manager.getId());

		assertThat(reports).hasSize(1);
		assertThat(reports.getFirst().user()).isSameAs(report);
		assertThat(reports.getFirst().team()).isSameAs(engineering);
		assertThat(reports.getFirst().jobRole()).isSameAs(engineer);
		assertThat(reports.getFirst().reportCount()).isEqualTo(2);
		assertThat(reports.getFirst().reports()).isEmpty();
	}

	@Test
	void returnsNoDirectReportsForAKnownLeafManager() {
		User manager = user("Manager", "manager@example.com", null, null, null, Set.of(UserRole.USER));
		when(userService.findUsersByManagerId(manager.getId())).thenReturn(List.of());

		assertThat(service.findUsersByManagerId(manager.getId())).isEmpty();
	}

	@Test
	void propagatesUnknownManagerFailure() {
		UUID managerId = UUID.randomUUID();
		when(userService.findUsersByManagerId(managerId)).thenThrow(new UserNotFoundException(managerId));

		assertThatThrownBy(() -> service.findUsersByManagerId(managerId))
				.isInstanceOf(UserNotFoundException.class);
	}

	@Test
	void recursiveTreesDeriveReportCountFromEmbeddedDirectReports() {
		User root = user("Root", "root@example.com", null, null, null, Set.of(UserRole.USER));
		User report = user("Report", "report@example.com", root.getId(), null, null, Set.of(UserRole.USER));
		stubCatalogues(root, report);

		OrgChartNode tree = service.getOrgChart().getFirst();

		assertThat(tree.reportCount()).isEqualTo(1);
		assertThat(tree.reports().getFirst().reportCount()).isZero();
	}

	@Test
	void rejectsADisconnectedCycleInsteadOfReturningOnlyTheValidRootTree() {
		User root = user("Root", "root@example.com", null, null, null, Set.of(UserRole.USER));
		User first = user("First", "first@example.com", null, null, null, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", first.getId(), null, null, Set.of(UserRole.USER));
		first.replaceProfile("First", second.getId(), null, first.getJobRole());
		stubCatalogues(root, first, second);

		assertThatThrownBy(service::getOrgChart)
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void buildsRootSelectionWithItsCompleteDescendantSubtree() {
		User root = user("Root", "root@example.com", null, null, null, Set.of(UserRole.USER));
		User firstReport = user("First Report", "first-report@example.com", root.getId(), null, null,
				Set.of(UserRole.USER));
		User secondReport = user("Second Report", "second-report@example.com", root.getId(), null, null,
				Set.of(UserRole.USER));
		User nestedReport = user("Nested Report", "nested-report@example.com", firstReport.getId(), null, null,
				Set.of(UserRole.USER));
		stubCatalogues(root, firstReport, secondReport, nestedReport);

		OrgChartNode focusedTree = service.getFocusedOrgChart(root.getId());

		assertTree(focusedTree, root.getId(),
				expectedNode(firstReport.getId(), expectedNode(nestedReport.getId())),
				expectedNode(secondReport.getId()));
	}

	@Test
	void wrapsSelectedSubtreeInAncestorsWithoutAncestorSiblingBranches() {
		User root = user("Root", "root@example.com", null, null, null, Set.of(UserRole.USER));
		User rootSibling = user("Root Sibling", "root-sibling@example.com", root.getId(), null, null,
				Set.of(UserRole.USER));
		User middle = user("Middle", "middle@example.com", root.getId(), null, null, Set.of(UserRole.USER));
		User middleSibling = user("Middle Sibling", "middle-sibling@example.com", middle.getId(), null, null,
				Set.of(UserRole.USER));
		User selected = user("Selected", "selected@example.com", middle.getId(), null, null, Set.of(UserRole.USER));
		User child = user("Child", "child@example.com", selected.getId(), null, null, Set.of(UserRole.USER));
		User grandchild = user("Grandchild", "grandchild@example.com", child.getId(), null, null,
				Set.of(UserRole.USER));
		stubCatalogues(root, rootSibling, middle, middleSibling, selected, child, grandchild);

		OrgChartNode focusedTree = service.getFocusedOrgChart(selected.getId());

		assertTree(focusedTree, root.getId(), expectedNode(middle.getId(),
				expectedNode(selected.getId(), expectedNode(child.getId(), expectedNode(grandchild.getId())))));
	}

	@Test
	void loadsEachCatalogueOnceForAFocusedTree() {
		User selected = user("Selected", "selected@example.com", null, null, null, Set.of(UserRole.USER));
		stubCatalogues(selected);

		service.getFocusedOrgChart(selected.getId());

		verify(userService, times(1)).list();
		verify(teamService, times(1)).list();
		verify(jobRoleService, times(1)).list();
	}

	@Test
	void throwsUserNotFoundForAnUnknownSelection() {
		User root = user("Root", "root@example.com", null, null, null, Set.of(UserRole.USER));
		stubCatalogues(root);
		UUID unknownUserId = UUID.randomUUID();

		assertThatThrownBy(() -> service.getFocusedOrgChart(unknownUserId))
				.isInstanceOf(com.jm.simpleorgchart.user.UserNotFoundException.class)
				.hasMessage("User not found: " + unknownUserId);
	}

	@Test
	void rejectsAMissingManagerInsteadOfReturningAPartialTree() {
		User selected = user("Selected", "selected@example.com", UUID.randomUUID(), null, null,
				Set.of(UserRole.USER));
		stubCatalogues(selected);

		assertThatThrownBy(() -> service.getFocusedOrgChart(selected.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("manager");
	}

	@Test
	void rejectsADuplicatedSelectedUserId() {
		User selected = user("Selected", "selected@example.com", null, null, null, Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(selected, selected));

		assertThatThrownBy(() -> service.getFocusedOrgChart(selected.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("Duplicate user ID");
	}

	@Test
	void rejectsASelectedUserWhoseManagerChainCycles() {
		User manager = user("Manager", "manager@example.com", null, null, null, Set.of(UserRole.USER));
		User selected = user("Selected", "selected@example.com", manager.getId(), null, null, Set.of(UserRole.USER));
		manager.replaceProfile("Manager", selected.getId(), null, manager.getJobRole());
		stubCatalogues(selected, manager);

		assertThatThrownBy(() -> service.getFocusedOrgChart(selected.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void buildsInducedTeamForestWithOnlyImmediateSameTeamEdges() {
		Team teamA = Team.create("Team A", "#111111");
		Team teamB = Team.create("Team B", "#222222");
		User alice = user("Alice", "alice@example.com", null, teamA.getId(), null, Set.of(UserRole.USER));
		User bob = user("Bob", "bob@example.com", alice.getId(), teamB.getId(), null, Set.of(UserRole.USER));
		User carol = user("Carol", "carol@example.com", bob.getId(), teamA.getId(), null, Set.of(UserRole.USER));
		User dana = user("Dana", "dana@example.com", alice.getId(), teamA.getId(), null, Set.of(UserRole.USER));
		stubCatalogues(List.of(teamA, teamB), alice, bob, carol, dana);

		List<OrgChartNode> forest = service.getFocusedTeamOrgChart(teamA.getId());

		assertThat(forest).hasSize(2);
		assertTree(forest.get(0), alice.getId(), expectedNode(dana.getId()));
		assertTree(forest.get(1), carol.getId());
		assertThat(forest).flatExtracting(OrgChartNode::reports)
				.extracting(node -> node.user().getId())
				.doesNotContain(bob.getId());
	}

	@Test
	void keepsSeparatedTeamMembersAsRootsWithTheirRealManagerIds() {
		Team teamA = Team.create("Team A", "#111111");
		Team teamB = Team.create("Team B", "#222222");
		User alice = user("Alice", "alice@example.com", null, teamA.getId(), null, Set.of(UserRole.USER));
		User bob = user("Bob", "bob@example.com", alice.getId(), teamB.getId(), null, Set.of(UserRole.USER));
		User carol = user("Carol", "carol@example.com", bob.getId(), teamA.getId(), null, Set.of(UserRole.USER));
		stubCatalogues(List.of(teamA, teamB), alice, bob, carol);

		List<OrgChartNode> forest = service.getFocusedTeamOrgChart(teamA.getId());

		assertThat(forest).extracting(node -> node.user().getId()).containsExactly(alice.getId(), carol.getId());
		assertThat(forest.get(1).user().getManagerId()).isEqualTo(bob.getId());
	}

	@Test
	void returnsEmptyForestForKnownTeamWithoutMembers() {
		Team emptyTeam = Team.create("Empty", "#111111");
		stubCatalogues(List.of(emptyTeam));

		assertThat(service.getFocusedTeamOrgChart(emptyTeam.getId())).isEmpty();
	}

	@Test
	void throwsTeamNotFoundForUnknownSelection() {
		Team knownTeam = Team.create("Known", "#111111");
		stubCatalogues(List.of(knownTeam));
		UUID unknownTeamId = UUID.randomUUID();

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(unknownTeamId))
				.isInstanceOf(com.jm.simpleorgchart.team.TeamNotFoundException.class)
				.hasMessage("Team not found: " + unknownTeamId);
	}

	@Test
	void loadsEachCatalogueOnceForAFocusedTeamForest() {
		Team team = Team.create("Team", "#111111");
		User member = user("Member", "member@example.com", null, team.getId(), null, Set.of(UserRole.USER));
		stubCatalogues(List.of(team), member);

		service.getFocusedTeamOrgChart(team.getId());

		verify(userService, times(1)).list();
		verify(teamService, times(1)).list();
		verify(jobRoleService, times(1)).list();
	}

	@Test
	void rejectsDuplicateUserIdsInFocusedTeamCatalogue() {
		Team team = Team.create("Team", "#111111");
		User member = user("Member", "member@example.com", null, team.getId(), null, Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(member, member));

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(team.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("Duplicate user ID");
	}

	@Test
	void rejectsMissingManagerIdsInFocusedTeamCatalogue() {
		Team team = Team.create("Team", "#111111");
		User member = user("Member", "member@example.com", UUID.randomUUID(), team.getId(), null,
				Set.of(UserRole.USER));
		stubCatalogues(List.of(team), member);

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(team.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("Missing manager");
	}

	@Test
	void rejectsSelfCycleInFocusedTeamCatalogue() {
		Team team = Team.create("Team", "#111111");
		User member = user("Member", "member@example.com", null, team.getId(), null, Set.of(UserRole.USER));
		member.replaceProfile("Member", member.getId(), team.getId(), member.getJobRole());
		stubCatalogues(List.of(team), member);

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(team.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void rejectsMultiUserSameTeamCycleInFocusedTeamCatalogue() {
		Team team = Team.create("Team", "#111111");
		User first = user("First", "first@example.com", null, team.getId(), null, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", first.getId(), team.getId(), null, Set.of(UserRole.USER));
		first.replaceProfile("First", second.getId(), team.getId(), first.getJobRole());
		stubCatalogues(List.of(team), first, second);

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(team.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void rejectsCrossTeamCycleInFocusedTeamCatalogue() {
		Team teamA = Team.create("Team A", "#111111");
		Team teamB = Team.create("Team B", "#222222");
		User first = user("First", "first@example.com", null, teamA.getId(), null, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", first.getId(), teamB.getId(), null, Set.of(UserRole.USER));
		first.replaceProfile("First", second.getId(), teamA.getId(), first.getJobRole());
		stubCatalogues(List.of(teamA, teamB), first, second);

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(teamA.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void rejectsDisconnectedCycleOutsideSelectedTeam() {
		Team teamA = Team.create("Team A", "#111111");
		Team teamB = Team.create("Team B", "#222222");
		User selectedMember = user("Alice", "alice@example.com", null, teamA.getId(), null, Set.of(UserRole.USER));
		User first = user("First", "first@example.com", null, teamB.getId(), null, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", first.getId(), teamB.getId(), null, Set.of(UserRole.USER));
		first.replaceProfile("First", second.getId(), teamB.getId(), first.getJobRole());
		stubCatalogues(List.of(teamA, teamB), selectedMember, first, second);

		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(teamA.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void acceptsSiblingsSharingPreviouslyValidatedManager() {
		Team team = Team.create("Team", "#111111");
		User manager = user("Manager", "manager@example.com", null, team.getId(), null, Set.of(UserRole.USER));
		User first = user("First", "first@example.com", manager.getId(), team.getId(), null, Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", manager.getId(), team.getId(), null, Set.of(UserRole.USER));
		stubCatalogues(List.of(team), manager, first, second);

		List<OrgChartNode> forest = service.getFocusedTeamOrgChart(team.getId());

		assertThat(forest).hasSize(1);
		assertTree(forest.getFirst(), manager.getId(), expectedNode(first.getId()), expectedNode(second.getId()));
	}

	private void stubCatalogues(User... users) {
		stubCatalogues(List.of(), users);
	}

	private void stubCatalogues(List<Team> teams, User... users) {
		when(userService.list()).thenReturn(List.of(users));
		when(teamService.list()).thenReturn(teams);
		when(jobRoleService.list()).thenReturn(List.of());
	}

	private static ExpectedNode expectedNode(UUID userId, ExpectedNode... reports) {
		return new ExpectedNode(userId, List.of(reports));
	}

	private static void assertTree(OrgChartNode actual, UUID expectedUserId, ExpectedNode... expectedReports) {
		assertThat(actual.user().getId()).isEqualTo(expectedUserId);
		assertThat(actual.reports()).hasSize(expectedReports.length);
		for (int index = 0; index < expectedReports.length; index++) {
			ExpectedNode expectedReport = expectedReports[index];
			assertTree(actual.reports().get(index), expectedReport.userId(),
					expectedReport.reports().toArray(ExpectedNode[]::new));
		}
	}

	private record ExpectedNode(UUID userId, List<ExpectedNode> reports) {
	}

	private static User user(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		return User.create(fullName, EmailAddress.of(email), managerId, teamId,
				jobRole == null ? JobRole.create("Test Role") : jobRole, roles);
	}
}

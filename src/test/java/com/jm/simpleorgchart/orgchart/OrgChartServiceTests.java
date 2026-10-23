package com.jm.simpleorgchart.orgchart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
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
		manager.replaceProfile("Manager", selected.getId(), null, null);
		stubCatalogues(selected, manager);

		assertThatThrownBy(() -> service.getFocusedOrgChart(selected.getId()))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	private void stubCatalogues(User... users) {
		when(userService.list()).thenReturn(List.of(users));
		when(teamService.list()).thenReturn(List.of());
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
		return User.create(fullName, EmailAddress.of(email), managerId, teamId, jobRole, roles);
	}
}

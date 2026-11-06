package com.jm.simpleorgchart.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@ExtendWith(MockitoExtension.class)
class OrganisationHealthServiceTests {

	@Mock
	private UserService userService;

	@Mock
	private TeamService teamService;

	@Mock
	private JobRoleService jobRoleService;

	private OrganisationHealthService service;

	@BeforeEach
	void setUp() {
		service = new OrganisationHealthService(userService, teamService, jobRoleService);
	}

	@Test
	void returnsFiniteZeroOverviewForAnEmptyOrganisationWithoutLoadingAdminData() {
		when(userService.list()).thenReturn(List.of());
		when(teamService.list()).thenReturn(List.of());

		OrganisationHealthSnapshot snapshot = service.calculate(false);

		assertThat(snapshot.overview().totalPeople()).isZero();
		assertThat(snapshot.overview().contractorCount()).isZero();
		assertThat(snapshot.overview().totalTeams()).isZero();
		assertThat(snapshot.overview().teamSizes()).isEmpty();
		assertThat(snapshot.overview().structure().managerCount()).isZero();
		assertThat(snapshot.overview().structure().averageManagerSpan()).isZero().isFinite();
		assertThat(snapshot.overview().structure().maximumManagerSpan()).isZero();
		assertThat(snapshot.overview().structure().averageReportingDepth()).isZero().isFinite();
		assertThat(snapshot.overview().structure().maximumReportingDepth()).isZero();
		assertThat(snapshot.attention()).isNull();
		verifyNoInteractions(jobRoleService);
	}

	@Test
	void calculatesStructureContractorsAndDeterministicallyOrderedTeamSizes() {
		JobRole role = JobRole.create("Engineer");
		Team engineering = Team.create("Engineering", "#3157d5");
		Team alpha = Team.create("Alpha", "#123abc");
		Team zulu = Team.create("Zulu", "#abcdef");
		Team empty = Team.create("Empty", "#ffffff");
		User root = user("Root", null, engineering.getId(), role, null);
		User firstReport = user("First", root.getId(), engineering.getId(), role, null);
		User secondReport = user("Second", root.getId(), zulu.getId(), role, "External Ltd");
		User grandchild = user("Grandchild", firstReport.getId(), alpha.getId(), role, null);
		when(userService.list()).thenReturn(List.of(root, firstReport, secondReport, grandchild));
		when(teamService.list()).thenReturn(List.of(zulu, empty, engineering, alpha));

		OrganisationHealthSnapshot snapshot = service.calculate(false);

		assertThat(snapshot.overview().totalPeople()).isEqualTo(4);
		assertThat(snapshot.overview().contractorCount()).isOne();
		assertThat(snapshot.overview().totalTeams()).isEqualTo(4);
		assertThat(snapshot.overview().teamSizes())
				.extracting(OrganisationHealthSnapshot.TeamSize::teamName)
				.containsExactly("Engineering", "Alpha", "Zulu", "Empty");
		assertThat(snapshot.overview().teamSizes())
				.extracting(OrganisationHealthSnapshot.TeamSize::memberCount)
				.containsExactly(2L, 1L, 1L, 0L);
		OrganisationHealthSnapshot.Structure structure = snapshot.overview().structure();
		assertThat(structure.managerCount()).isEqualTo(2);
		assertThat(structure.averageManagerSpan()).isEqualTo(1.5);
		assertThat(structure.maximumManagerSpan()).isEqualTo(2);
		assertThat(structure.averageReportingDepth()).isEqualTo(1.0);
		assertThat(structure.maximumReportingDepth()).isEqualTo(2);
		assertThat(snapshot.attention()).isNull();
		verifyNoInteractions(jobRoleService);
	}

	@Test
	void treatsZeroOrOneRootAsHealthy() {
		when(userService.list()).thenReturn(List.of());
		when(teamService.list()).thenReturn(List.of());
		when(jobRoleService.list()).thenReturn(List.of());

		OrganisationHealthSnapshot.Attention emptyAttention = service.calculate(true).attention();

		assertThat(emptyAttention.additionalRootCount()).isZero();
		assertThat(emptyAttention.rootCandidates()).isEmpty();

		JobRole role = JobRole.create("Director");
		User root = user("Root", null, null, role, null);
		when(userService.list()).thenReturn(List.of(root));
		when(jobRoleService.list()).thenReturn(List.of(role));

		OrganisationHealthSnapshot.Attention attention = service.calculate(true).attention();

		assertThat(attention.additionalRootCount()).isZero();
		assertThat(attention.rootCandidates()).isEmpty();
	}

	@Test
	void calculatesAttentionListsWithStableOrderingAndAllRootCandidates() {
		JobRole engineer = JobRole.create("Software Engineer");
		JobRole typo = JobRole.create("Software Enginer");
		Team alphaSolo = Team.create("Alpha Solo", "#111111");
		Team zuluSolo = Team.create("Zulu Solo", "#222222");
		Team pair = Team.create("Pair", "#333333");
		Team empty = Team.create("Empty", "#444444");
		User charlieRoot = user("Charlie", null, alphaSolo.getId(), engineer, null);
		User aliceRoot = user("Alice", null, zuluSolo.getId(), engineer, null);
		User bobRoot = user("Bob", null, pair.getId(), engineer, null);
		User pairMember = user("Pair Member", bobRoot.getId(), pair.getId(), engineer, null);
		User withoutTeam = user("Aaron No Team", bobRoot.getId(), null, engineer, null);
		User incomplete = User.provision(
				"Zelda Incomplete",
				EmailAddress.of("zelda@example.com"),
				Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(
				charlieRoot, aliceRoot, bobRoot, pairMember, withoutTeam, incomplete));
		when(teamService.list()).thenReturn(List.of(zuluSolo, empty, pair, alphaSolo));
		when(jobRoleService.list()).thenReturn(List.of(typo, engineer));

		OrganisationHealthSnapshot.Attention attention = service.calculate(true).attention();

		assertThat(attention.additionalRootCount()).isEqualTo(3);
		assertThat(attention.rootCandidates())
				.extracting(OrganisationHealthSnapshot.Person::fullName)
				.containsExactly("Alice", "Bob", "Charlie", "Zelda Incomplete");
		assertThat(attention.peopleWithoutTeams())
				.extracting(OrganisationHealthSnapshot.Person::fullName)
				.containsExactly("Aaron No Team", "Zelda Incomplete");
		assertThat(attention.incompleteProfiles())
				.extracting(OrganisationHealthSnapshot.Person::fullName)
				.containsExactly("Zelda Incomplete");
		assertThat(attention.onePersonTeams())
				.extracting(OrganisationHealthSnapshot.TeamIndicator::teamName)
				.containsExactly("Alpha Solo", "Zulu Solo");
		assertThat(attention.similarJobRoles()).singleElement().satisfies(pairing -> {
			assertThat(pairing.firstRoleName()).isEqualTo("Software Engineer");
			assertThat(pairing.secondRoleName()).isEqualTo("Software Enginer");
		});
		verify(jobRoleService).list();
	}

	@Test
	void flagsOnlyManagerSpansAboveTenAndOrdersWiderManagersFirst() {
		JobRole role = JobRole.create("Manager");
		User root = user("Root", null, null, role, null);
		User managerTen = user("Zed Ten", root.getId(), null, role, null);
		User managerEleven = user("Amy Eleven", root.getId(), null, role, null);
		User managerTwelve = user("Bea Twelve", root.getId(), null, role, null);
		List<User> users = new java.util.ArrayList<>(List.of(root, managerTen, managerEleven, managerTwelve));
		addReports(users, managerTen, 10, role);
		addReports(users, managerEleven, 11, role);
		addReports(users, managerTwelve, 12, role);
		when(userService.list()).thenReturn(users);
		when(teamService.list()).thenReturn(List.of());
		when(jobRoleService.list()).thenReturn(List.of(role));

		OrganisationHealthSnapshot.Attention attention = service.calculate(true).attention();

		assertThat(attention.wideManagerSpans())
				.extracting(span -> span.fullName() + ":" + span.directReportCount())
				.containsExactly("Bea Twelve:12", "Amy Eleven:11");
	}

	@Test
	void rejectsMissingManagersAndDisconnectedCycles() {
		JobRole role = JobRole.create("Engineer");
		User missingManager = user("Missing", UUID.randomUUID(), null, role, null);
		when(userService.list()).thenReturn(List.of(missingManager));
		when(teamService.list()).thenReturn(List.of());

		assertThatThrownBy(() -> service.calculate(true))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("manager");

		User root = user("Root", null, null, role, null);
		User first = user("First", null, null, role, null);
		User second = user("Second", first.getId(), null, role, null);
		first.replaceProfile("First", second.getId(), null, role);
		when(userService.list()).thenReturn(List.of(root, first, second));

		assertThatThrownBy(() -> service.calculate(true))
				.isInstanceOf(InvalidOrgChartException.class)
				.hasMessageContaining("cycle");
	}

	private static void addReports(List<User> users, User manager, int count, JobRole role) {
		for (int index = 0; index < count; index++) {
			users.add(user(manager.getFullName() + " Report " + index, manager.getId(), null, role, null));
		}
	}

	private static User user(
			String fullName,
			UUID managerId,
			UUID teamId,
			JobRole role,
			String supplierName) {
		return User.create(
				fullName,
				EmailAddress.of(fullName.toLowerCase().replace(' ', '.') + "@example.com"),
				managerId,
				teamId,
				role,
				supplierName,
				Set.of(UserRole.USER));
	}
}

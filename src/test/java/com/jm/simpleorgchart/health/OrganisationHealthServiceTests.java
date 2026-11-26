package com.jm.simpleorgchart.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@ExtendWith(MockitoExtension.class)
class OrganisationHealthServiceTests {
	@Mock UserService userService;
	@Mock TeamService teamService;
	@Mock JobRoleService jobRoleService;
	@Mock PositionRepository positions;
	@InjectMocks OrganisationHealthService service;
	final JobRole role = JobRole.create("Engineer");

	@Test
	void emptyOrganisationHasFiniteZeroMetricsAndNoPrivateFindings() {
		var result = service.calculate(false);
		assertThat(result.overview().totalPeople()).isZero();
		assertThat(result.overview().structure().averageManagerSpan()).isZero();
		assertThat(result.overview().structure().averageReportingDepth()).isZero();
		assertThat(result.attention()).isNull();
		assertThat(result.overview().vacancyRate()).isZero();
		assertThat(result.overview().totalPositions()).isZero();
		assertThat(result.overview().occupiedPositions()).isZero();
		assertThat(result.overview().vacantPositions()).isZero();
	}

	@Test
	void vacantPositionsParticipateInStructureEvenWithoutPeople() {
		var root = Position.create(null, null, role);
		var manager = Position.create(root.getId(), null, role);
		var leaf = Position.create(manager.getId(), null, role);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, manager, leaf));
		var result = service.calculate(false);
		assertThat(result.overview().structure().managerCount()).isEqualTo(2);
		assertThat(result.overview().structure().maximumReportingDepth()).isEqualTo(2);
	}

	@Test
	void separatesPeopleFromPositionsAndCountsTeamsByOccupancy() {
		var team = Team.create("Engineering", "#123abc");
		var root = Position.create(null, team.getId(), role);
		var manager = Position.create(root.getId(), team.getId(), role);
		var leaf = Position.create(manager.getId(), team.getId(), role);
		var vacantLeaf = Position.create(manager.getId(), team.getId(), role);
		var secondRoot = Position.create(null, null, role);
		var person = User.create("Ada", EmailAddress.of("ada@example.com"), leaf.getId(), "Supplier", Set.of(UserRole.USER));
		person.completeProfile();
		var pending = User.provision("Pending", EmailAddress.of("pending@example.com"), Set.of(UserRole.USER));
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, manager, leaf, vacantLeaf, secondRoot));
		when(userService.list()).thenReturn(List.of(person, pending));
		when(teamService.list()).thenReturn(List.of(team));
		when(jobRoleService.list()).thenReturn(List.of(role));
		var result = service.calculate(true);
		assertThat(result.overview().totalPeople()).isEqualTo(2);
		assertThat(result.overview().contractorCount()).isOne();
		assertThat(result.overview().totalPositions()).isEqualTo(5);
		assertThat(result.overview().occupiedPositions()).isOne();
		assertThat(result.overview().vacantPositions()).isEqualTo(4);
		assertThat(result.overview().vacancyRate()).isEqualTo(80.0);
		assertThat(result.overview().teamSizes()).singleElement().satisfies(t -> assertThat(t.memberCount()).isOne());
		assertThat(result.overview().structure().averageManagerSpan()).isEqualTo(1.5);
		assertThat(result.overview().structure().averageReportingDepth()).isEqualTo(1.0);
		assertThat(result.overview().structure().maximumManagerSpan()).isEqualTo(2);
		assertThat(result.attention().additionalRootCount()).isOne();
		assertThat(result.attention().rootCandidates()).extracting(OrganisationHealthSnapshot.PositionIndicator::positionId)
				.containsExactlyInAnyOrder(root.getId(), secondRoot.getId());
		assertThat(result.attention().rootCandidates()).allSatisfy(p -> assertThat(p.vacant()).isTrue());
		assertThat(result.attention().vacantManagers()).extracting(OrganisationHealthSnapshot.ManagerSpan::directReportCount).containsExactly(2L, 1L);
		assertThat(result.attention().positionsWithoutTeams()).singleElement().satisfies(p -> assertThat(p.positionId()).isEqualTo(secondRoot.getId()));
		assertThat(result.attention().incompleteProfiles()).singleElement().satisfies(p -> assertThat(p.userId()).isEqualTo(pending.getId()));
		assertThat(result.attention().onePersonTeams()).hasSize(1);
		verify(positions).findAllByOrderByIdAsc();
		verify(userService).list();
		verify(teamService).list();
		verify(jobRoleService).list();
		verifyNoMoreInteractions(positions, userService, teamService, jobRoleService);
	}

	@Test
	void roundsPercentAndAverageDepthHalfUpToOneDecimalOnTheServer() {
		var root = Position.create(null, null, role);
		var first = Position.create(root.getId(), null, role);
		var second = Position.create(root.getId(), null, role);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, first, second));
		when(userService.list()).thenReturn(List.of(User.create("Ada", EmailAddress.of("ada@example.com"), root.getId(), Set.of(UserRole.USER))));
		var result = service.calculate(false);
		assertThat(result.overview().vacancyRate()).isEqualTo(66.7);
		assertThat(result.overview().structure().averageReportingDepth()).isEqualTo(0.7);
		verifyNoInteractions(jobRoleService);
	}

	@Test
	void flagsWidePositionsIncludingVacantManagersOnlyAboveTen() {
		var root = Position.create(null, null, role);
		var ten = Position.create(root.getId(), null, role);
		var eleven = Position.create(root.getId(), null, role);
		var graph = new ArrayList<>(List.of(root, ten, eleven));
		for (int i = 0; i < 10; i++) {
			graph.add(Position.create(ten.getId(), null, role));
		}
		for (int i = 0; i < 11; i++) {
			graph.add(Position.create(eleven.getId(), null, role));
		}
		when(positions.findAllByOrderByIdAsc()).thenReturn(graph);
		when(jobRoleService.list()).thenReturn(List.of(role));
		var result = service.calculate(true);
		assertThat(result.attention().wideManagerSpans()).singleElement().satisfies(p -> {
			assertThat(p.positionId()).isEqualTo(eleven.getId());
			assertThat(p.directReportCount()).isEqualTo(11);
			assertThat(p.vacant()).isTrue();
		});
		assertThat(result.overview().vacancyRate()).isEqualTo(100);
	}

	@Test
	void validatesEveryComponentForOrphansCyclesAndDuplicatePositions() {
		var root = Position.create(null, null, role);
		var orphan = Position.create(UUID.randomUUID(), null, role);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, orphan));
		assertThatThrownBy(() -> service.calculate(false)).isInstanceOf(InvalidOrgChartException.class).hasMessageContaining("manager");
		var first = Position.create(null, null, role);
		var second = Position.create(first.getId(), null, role);
		first.replaceDetails(second.getId(), null, role);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, first, second));
		assertThatThrownBy(() -> service.calculate(false)).isInstanceOf(InvalidOrgChartException.class).hasMessageContaining("cycle");
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, root));
		assertThatThrownBy(() -> service.calculate(false)).isInstanceOf(InvalidOrgChartException.class).hasMessageContaining("Duplicate position");
	}

	@Test
	void rejectsUnknownAndDuplicateOccupancyRatherThanReportingImpossibleTotals() {
		var root = Position.create(null, null, role);
		var person = User.create("Ada", EmailAddress.of("ada@example.com"), root.getId(), Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(person));
		assertThatThrownBy(() -> service.calculate(false)).isInstanceOf(InvalidOrgChartException.class);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root));
		var other = User.create("Other", EmailAddress.of("other@example.com"), root.getId(), Set.of(UserRole.USER));
		when(userService.list()).thenReturn(List.of(person, other));
		assertThatThrownBy(() -> service.calculate(false)).isInstanceOf(InvalidOrgChartException.class);
	}

	@Test
	void handlesDeepVacantHierarchyIteratively() {
		List<Position> graph = new ArrayList<>();
		UUID manager = null;
		for (int i = 0; i < 20000; i++) {
			var position = Position.create(manager, null, role);
			graph.add(position);
			manager = position.getId();
		}
		Collections.reverse(graph);
		when(positions.findAllByOrderByIdAsc()).thenReturn(graph);
		assertThat(service.calculate(false).overview().structure().maximumReportingDepth()).isEqualTo(19999);
	}


	@Test
	void incompleteProfilesMatchTheExistingOnboardingFilterIncludingOccupiedPendingUsers() {
		var position = Position.create(null, null, role);
		var pending = User.create("Pending", EmailAddress.of("pending@example.com"), position.getId(), Set.of(UserRole.USER));
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(position));
		when(userService.list()).thenReturn(List.of(pending));
		when(jobRoleService.list()).thenReturn(List.of(role));
		assertThat(service.calculate(true).attention().incompleteProfiles()).singleElement()
				.satisfies(person -> assertThat(person.userId()).isEqualTo(pending.getId()));
		pending.completeProfile();
		assertThat(service.calculate(true).attention().incompleteProfiles()).isEmpty();
	}

	@Test
	void roundsAverageSpanHalfUpAtTheExactTie() {
		var root = Position.create(null, null, role);
		var first = Position.create(root.getId(), null, role);
		var second = Position.create(first.getId(), null, role);
		var third = Position.create(second.getId(), null, role);
		var fourth = Position.create(third.getId(), null, role);
		var leaf = Position.create(root.getId(), null, role);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, first, second, third, fourth, leaf));
		assertThat(service.calculate(false).overview().structure().averageManagerSpan()).isEqualTo(1.3);
	}

}

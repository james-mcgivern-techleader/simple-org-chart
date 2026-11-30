package com.jm.simpleorgchart.orgchart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserNotFoundException;

@ExtendWith(MockitoExtension.class)
class OrgChartServiceTests {
	@Mock OrgChartDisclosureRepository disclosure;
	@Mock PositionRepository positions;
	@Mock UserRepository users;
	@Mock TeamService teamService;
	@Mock JobRoleService jobRoleService;
	@InjectMocks OrgChartService service;
	JobRole role = JobRole.create("Engineer");
	Team team = Team.create("Platform", "#123abc");


	@Test void preservesVacantRootsAndVacantManagersWithOccupiedReports() {
		Position root = position(null, team.getId());
		Position manager = position(root.getId(), null);
		Position report = position(manager.getId(), team.getId());
		Position vacantRoot = position(null, null);
		User chief = occupant(root), engineer = occupant(report);
		graph(List.of(root, manager, report, vacantRoot), List.of(chief, engineer));
		var forest = service.getOrgChart();
		assertThat(forest).hasSize(2);
		assertNode(forest.getFirst(), root, chief, 1);
		assertNode(forest.getFirst().reports().getFirst(), manager, null, 1);
		assertNode(forest.getFirst().reports().getFirst().reports().getFirst(), report, engineer, 0);
		assertNode(forest.get(1), vacantRoot, null, 0);
	}

	@Test void defaultLoadsOnlyOneLevelButCountsUnloadedPositionReports() {
		Position root = position(null, null), manager = position(root.getId(), null);
		Position leaf = position(manager.getId(), null);
		graph(List.of(root, manager, leaf), List.of());
		var forest = service.getDefaultOrgChart();
		assertThat(forest).hasSize(1);
		assertNode(forest.getFirst(), root, null, 1);
		assertNode(forest.getFirst().reports().getFirst(), manager, null, 1);
		assertThat(forest.getFirst().reports().getFirst().reports()).isEmpty();
	}

	@Test void focusedUserResolvesOccupancyAndRetainsVacantAncestorsWithoutSiblings() {
		Position root = position(null, null), selected = position(root.getId(), null);
		Position sibling = position(root.getId(), null), leaf = position(selected.getId(), null);
		User user = occupant(selected);
		graph(List.of(root, selected, sibling, leaf), List.of(user));
		OrgChartNode result = service.getFocusedOrgChart(user.getId());
		assertNode(result, root, null, 2);
		assertThat(result.reports()).hasSize(1);
		assertNode(result.reports().getFirst(), selected, user, 1);
		assertNode(result.reports().getFirst().reports().getFirst(), leaf, null, 0);
	}

	@Test void teamFocusIncludesVacanciesAndPreservesOmittedManagerPosition() {
		Position root = position(null, team.getId()), outsider = position(root.getId(), null);
		Position isolated = position(outsider.getId(), team.getId()), child = position(root.getId(), team.getId());
		graph(List.of(root, outsider, isolated, child), List.of());
		var forest = service.getFocusedTeamOrgChart(team.getId());
		assertThat(forest).hasSize(2);
		assertNode(forest.getFirst(), root, null, 1);
		assertNode(forest.getFirst().reports().getFirst(), child, null, 0);
		assertNode(forest.get(1), isolated, null, 0);
	}

	@Test void deletingOccupantChangesDecorationOnly() {
		Position root = position(null, null), child = position(root.getId(), null);
		User user = occupant(root);
		graph(List.of(root, child), List.of(user));
		assertNode(service.getOrgChart().getFirst(), root, user, 1);
		graph(List.of(root, child), List.of());
		var after = service.getOrgChart().getFirst();
		assertNode(after, root, null, 1);
		assertNode(after.reports().getFirst(), child, null, 0);
	}

	@Test void rejectsDisconnectedCycleBeforeEveryExistingRead() {
		Position root = position(null, team.getId()), a = position(null, null), b = position(a.getId(), null);
		a.replaceDetails(b.getId(), null, role);
		User user = occupant(root);
		graph(List.of(root, a, b), List.of(user));
		assertInvalidReads(user);
	}

	@Test void rejectsDisconnectedDanglingManagerBeforeEveryExistingRead() {
		Position root = position(null, team.getId()), orphan = position(UUID.randomUUID(), null);
		User user = occupant(root);
		graph(List.of(root, orphan), List.of(user));
		assertInvalidReads(user);
	}

	@Test void rejectsDuplicateOccupantsBeforeEveryExistingRead() {
		Position root = position(null, team.getId());
		User first = occupant(root);
		graph(List.of(root), List.of(first, occupant(root)));
		assertInvalidReads(first);
	}

	@Test void rejectsDuplicatePositionIds() {
		Position root = position(null, null);
		when(positions.findAllByOrderByIdAsc()).thenReturn(List.of(root, root));
		assertThatThrownBy(service::getOrgChart).isInstanceOf(InvalidOrgChartException.class);
	}

	@Test void returnsEmptyForestAndUnknownReferenceErrors() {
		graph(List.of(), List.of());
		assertThat(service.getOrgChart()).isEmpty();
		assertThat(service.getDefaultOrgChart()).isEmpty();
		assertThat(service.getFocusedTeamOrgChart(team.getId())).isEmpty();
		assertThatThrownBy(() -> service.getFocusedOrgChart(UUID.randomUUID())).isInstanceOf(UserNotFoundException.class);
		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(UUID.randomUUID())).isInstanceOf(TeamNotFoundException.class);
	}

	@Test void rejectsReportLookupThatDisagreesWithValidatedParentLinks() {
		Position root = position(null, null), child = position(root.getId(), null), outside = position(null, null);
		graph(List.of(root, child, outside), List.of());
		for (List<UUID> result : List.of(List.<UUID>of(), List.of(outside.getId()), List.of(child.getId(), child.getId()))) {
			when(positions.findReportIdsByManagerPositionId(root.getId())).thenReturn(result);
			assertThatThrownBy(() -> service.findReportsByPositionId(root.getId())).isInstanceOf(InvalidOrgChartException.class);
		}
	}

	@Test void provisionedUsersDoNotCreateChartNodes() {
		User pending = User.provision("Pending", EmailAddress.of("pending@example.com"), Set.of(UserRole.USER));
		graph(List.of(), List.of(pending));
		assertThat(service.getOrgChart()).isEmpty();
		assertThatThrownBy(() -> service.getFocusedOrgChart(pending.getId())).isInstanceOf(UserNotFoundException.class);
	}

	private void assertInvalidReads(User user) {
		assertThatThrownBy(service::getOrgChart).isInstanceOf(InvalidOrgChartException.class);
		assertThatThrownBy(service::getDefaultOrgChart).isInstanceOf(InvalidOrgChartException.class);
		assertThatThrownBy(() -> service.getFocusedOrgChart(user.getId())).isInstanceOf(InvalidOrgChartException.class);
		assertThatThrownBy(() -> service.getFocusedTeamOrgChart(team.getId())).isInstanceOf(InvalidOrgChartException.class);
		assertThatThrownBy(() -> service.getFocusedPositionOrgChart(user.getPositionId())).isInstanceOf(InvalidOrgChartException.class);
		assertThatThrownBy(() -> service.findReportsByPositionId(user.getPositionId())).isInstanceOf(InvalidOrgChartException.class);
	}
	private void graph(List<Position> rows, List<User> occupants) {
		when(teamService.list()).thenReturn(List.of(team));
		when(jobRoleService.list()).thenReturn(List.of(role));
		when(positions.findAllByOrderByIdAsc()).thenReturn(rows);
		when(users.findAllByOrderByIdAsc()).thenReturn(occupants);
	}
	private Position position(UUID manager, UUID teamId) { return Position.create(manager, teamId, role); }
	private User occupant(Position position) {
		return User.create("Person", EmailAddress.of(UUID.randomUUID() + "@example.com"), position.getId(), Set.of(UserRole.USER));
	}
	private void assertNode(OrgChartNode node, Position position, User user, long count) {
		assertThat(OrgChartResponse.from(node)).extracting("id", "managerPositionId", "occupancy", "reportCount")
				.containsExactly(position.getId(), position.getManagerPositionId(), user == null ? "VACANT" : "OCCUPIED", count);
		assertThat(node.jobRole()).isSameAs(role);
		assertThat(node.team()).isEqualTo(position.getTeamId() == null ? null : team);
		if (user == null) assertThat(OrgChartResponse.from(node)).extracting("occupant").isNull();
		else assertThat(OrgChartResponse.from(node)).extracting("occupant.id").isEqualTo(user.getId());
	}
}

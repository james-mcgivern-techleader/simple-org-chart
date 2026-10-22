package com.jm.simpleorgchart.devdata;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@ExtendWith(MockitoExtension.class)
class DevDataSeederTests {

	@Mock
	private TeamRepository teamRepository;

	@Mock
	private JobRoleRepository jobRoleRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private TeamService teamService;

	@Mock
	private JobRoleService jobRoleService;

	@Mock
	private UserService userService;

	private DevDataSeeder seeder;

	@BeforeEach
	void setUp() {
		seeder = new DevDataSeeder(
				teamRepository,
				jobRoleRepository,
				userRepository,
				teamService,
				jobRoleService,
				userService);
	}

	@Test
	void seedsOnlyWhenAllDomainTablesAreEmpty() throws Exception {
		JobRole cto = JobRole.create("CTO");
		JobRole engineeringManager = JobRole.create("Engineering Manager");
		JobRole techTeamLead = JobRole.create("Tech Team Lead");
		Team teamA = Team.create("Team A", "#2563eb");
		Team teamB = Team.create("Team B", "#16a34a");
		Team teamC = Team.create("Team C", "#d97706");
		User alex = User.create(
				"Alex Morgan",
				EmailAddress.of("alex.morgan@example.test"),
				null,
				null,
				cto,
				Set.of(UserRole.USER));

		when(jobRoleService.create("CTO")).thenReturn(cto);
		when(jobRoleService.create("Engineering Manager")).thenReturn(engineeringManager);
		when(jobRoleService.create("Tech Team Lead")).thenReturn(techTeamLead);
		when(teamService.create("Team A", "#2563eb")).thenReturn(teamA);
		when(teamService.create("Team B", "#16a34a")).thenReturn(teamB);
		when(teamService.create("Team C", "#d97706")).thenReturn(teamC);

		UserCommand alexCommand = new UserCommand(
				"Alex Morgan",
				"alex.morgan@example.test",
				null,
				null,
				cto.getId(),
				Set.of(UserRole.USER));
		UserCommand samCommand = new UserCommand(
				"Sam Taylor",
				"sam.taylor@example.test",
				alex.getId(),
				teamA.getId(),
				engineeringManager.getId(),
				Set.of(UserRole.USER));
		UserCommand jordanCommand = new UserCommand(
				"Jordan Lee",
				"jordan.lee@example.test",
				alex.getId(),
				teamB.getId(),
				engineeringManager.getId(),
				Set.of(UserRole.USER));
		when(userService.create(alexCommand)).thenReturn(alex);

		seeder.run(null);

		InOrder creationOrder = inOrder(jobRoleService, teamService, userService);
		creationOrder.verify(jobRoleService).create("CTO");
		creationOrder.verify(jobRoleService).create("Engineering Manager");
		creationOrder.verify(jobRoleService).create("Tech Team Lead");
		creationOrder.verify(teamService).create("Team A", "#2563eb");
		creationOrder.verify(teamService).create("Team B", "#16a34a");
		creationOrder.verify(teamService).create("Team C", "#d97706");
		creationOrder.verify(userService).create(alexCommand);
		creationOrder.verify(userService).create(samCommand);
		creationOrder.verify(userService).create(jordanCommand);
		creationOrder.verifyNoMoreInteractions();
	}

	@Test
	void skipsWhenUsersExist() throws Exception {
		when(userRepository.count()).thenReturn(1L);

		seeder.run(null);

		verifyNoInteractions(teamService, jobRoleService, userService);
	}

	@Test
	void skipsWhenTeamsExist() throws Exception {
		when(teamRepository.count()).thenReturn(1L);

		seeder.run(null);

		verifyNoInteractions(teamService, jobRoleService, userService);
	}

	@Test
	void skipsWhenJobRolesExist() throws Exception {
		when(jobRoleRepository.count()).thenReturn(1L);

		seeder.run(null);

		verifyNoInteractions(teamService, jobRoleService, userService);
	}

	@Test
	void propagatesSeedFailure() {
		IllegalStateException failure = new IllegalStateException("seed failed");
		when(jobRoleService.create("CTO")).thenThrow(failure);

		assertThatThrownBy(() -> seeder.run(null)).isSameAs(failure);

		verifyNoInteractions(teamService, userService);
	}
}

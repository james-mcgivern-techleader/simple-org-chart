package com.jm.simpleorgchart.devdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
		JobRole engineer = JobRole.create("Engineer");
		Team teamA = Team.create("Team A", "#2563eb");
		Team teamB = Team.create("Team B", "#16a34a");
		Team teamC = Team.create("Team C", "#d97706");

		when(jobRoleService.create("CTO")).thenReturn(cto);
		when(jobRoleService.create("Engineering Manager")).thenReturn(engineeringManager);
		when(jobRoleService.create("Tech Team Lead")).thenReturn(techTeamLead);
		when(jobRoleService.create("Engineer")).thenReturn(engineer);
		when(teamService.create("Team A", "#2563eb")).thenReturn(teamA);
		when(teamService.create("Team B", "#16a34a")).thenReturn(teamB);
		when(teamService.create("Team C", "#d97706")).thenReturn(teamC);
		Map<String, User> createdUsers = new HashMap<>();
		when(userService.create(any(UserCommand.class))).thenAnswer(invocation -> {
			UserCommand command = invocation.getArgument(0);
			User user = User.create(
					command.fullName(),
					EmailAddress.of(command.email()),
					command.managerId(),
					command.teamId(),
					null,
					command.roles());
			createdUsers.put(command.email(), user);
			return user;
		});

		seeder.run(null);

		verify(jobRoleService).create("CTO");
		verify(jobRoleService).create("Engineering Manager");
		verify(jobRoleService).create("Tech Team Lead");
		verify(jobRoleService).create("Engineer");
		verify(teamService).create("Team A", "#2563eb");
		verify(teamService).create("Team B", "#16a34a");
		verify(teamService).create("Team C", "#d97706");

		ArgumentCaptor<UserCommand> commands = ArgumentCaptor.forClass(UserCommand.class);
		verify(userService, times(19)).create(commands.capture());
		assertThat(commands.getAllValues()).containsExactly(
				command("Alex Morgan", "alex.morgan@example.test", null, null, cto),
				command("Sam Taylor", "sam.taylor@example.test", createdUsers.get("alex.morgan@example.test"), teamA,
						engineeringManager),
				command("Jordan Lee", "jordan.lee@example.test", createdUsers.get("alex.morgan@example.test"), teamB,
						engineeringManager),
				command("Priya Shah", "priya.shah@example.test", createdUsers.get("sam.taylor@example.test"), teamA,
						techTeamLead),
				command("Marcus Chen", "marcus.chen@example.test", createdUsers.get("sam.taylor@example.test"), teamA,
						techTeamLead),
				command("Elena Garcia", "elena.garcia@example.test", createdUsers.get("jordan.lee@example.test"), teamB,
						techTeamLead),
				command("Noah Williams", "noah.williams@example.test", createdUsers.get("jordan.lee@example.test"), teamB,
						techTeamLead),
				command("Aisha Patel", "aisha.patel@example.test", createdUsers.get("priya.shah@example.test"), teamA, engineer),
				command("Ben Carter", "ben.carter@example.test", createdUsers.get("priya.shah@example.test"), teamA, engineer),
				command("Chloe Martin", "chloe.martin@example.test", createdUsers.get("priya.shah@example.test"), teamA,
						engineer),
				command("Daniel Kim", "daniel.kim@example.test", createdUsers.get("marcus.chen@example.test"), teamA, engineer),
				command("Eva Brown", "eva.brown@example.test", createdUsers.get("marcus.chen@example.test"), teamA, engineer),
				command("Felix Johnson", "felix.johnson@example.test", createdUsers.get("marcus.chen@example.test"), teamA,
						engineer),
				command("Grace Wilson", "grace.wilson@example.test", createdUsers.get("elena.garcia@example.test"), teamB,
						engineer),
				command("Hugo Silva", "hugo.silva@example.test", createdUsers.get("elena.garcia@example.test"), teamB, engineer),
				command("Isla Thompson", "isla.thompson@example.test", createdUsers.get("elena.garcia@example.test"), teamB,
						engineer),
				command("Jack Robinson", "jack.robinson@example.test", createdUsers.get("noah.williams@example.test"), teamB,
						engineer),
				command("Kira Ahmed", "kira.ahmed@example.test", createdUsers.get("noah.williams@example.test"), teamB, engineer),
				command("Liam Davis", "liam.davis@example.test", createdUsers.get("noah.williams@example.test"), teamB, engineer));
	}

	private UserCommand command(String fullName, String email, User manager, Team team, JobRole jobRole) {
		return new UserCommand(
				fullName,
				email,
				manager == null ? null : manager.getId(),
				team == null ? null : team.getId(),
				jobRole.getId(),
				Set.of(UserRole.USER));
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

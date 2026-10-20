package com.jm.simpleorgchart.orgchart;

import static org.assertj.core.api.Assertions.assertThat;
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

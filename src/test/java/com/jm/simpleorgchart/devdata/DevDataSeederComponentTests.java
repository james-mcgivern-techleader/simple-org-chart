package com.jm.simpleorgchart.devdata;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.UserIdentityRepository;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class DevDataSeederComponentTests extends PostgresIntegrationTest {

	@Autowired
	private DevDataSeeder seeder;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private UserIdentityRepository userIdentityRepository;

	@Test
	void seedsApprovedDevelopmentOrganisation() {
		assertThat(teamSnapshots()).containsExactly(
				new TeamSnapshot(team("Team A").getId(), "Team A", "#2563eb"),
				new TeamSnapshot(team("Team B").getId(), "Team B", "#16a34a"),
				new TeamSnapshot(team("Team C").getId(), "Team C", "#d97706"));
		assertThat(jobRoleSnapshots()).extracting(JobRoleSnapshot::name)
				.containsExactly("CTO", "Engineering Manager", "Tech Team Lead");
		assertThat(userSnapshots()).extracting(UserSnapshot::email)
				.containsExactly(
						"alex.morgan@example.test",
						"jordan.lee@example.test",
						"sam.taylor@example.test");

		User alex = user("alex.morgan@example.test");
		User sam = user("sam.taylor@example.test");
		User jordan = user("jordan.lee@example.test");
		Team teamA = team("Team A");
		Team teamB = team("Team B");

		assertThat(alex.getFullName()).isEqualTo("Alex Morgan");
		assertThat(alex.getManagerId()).isNull();
		assertThat(alex.getTeamId()).isNull();
		assertThat(alex.getJobRole().getName()).isEqualTo("CTO");
		assertThat(alex.getRoles()).containsExactly(UserRole.USER);

		assertThat(sam.getFullName()).isEqualTo("Sam Taylor");
		assertThat(sam.getManagerId()).isEqualTo(alex.getId());
		assertThat(sam.getTeamId()).isEqualTo(teamA.getId());
		assertThat(sam.getJobRole().getName()).isEqualTo("Engineering Manager");
		assertThat(sam.getRoles()).containsExactly(UserRole.USER);

		assertThat(jordan.getFullName()).isEqualTo("Jordan Lee");
		assertThat(jordan.getManagerId()).isEqualTo(alex.getId());
		assertThat(jordan.getTeamId()).isEqualTo(teamB.getId());
		assertThat(jordan.getJobRole().getName()).isEqualTo("Engineering Manager");
		assertThat(jordan.getRoles()).containsExactly(UserRole.USER);

		UUID teamCId = team("Team C").getId();
		UUID techTeamLeadId = jobRole("Tech Team Lead").getId();
		assertThat(userRepository.findAll())
				.noneMatch(user -> teamCId.equals(user.getTeamId()))
				.noneMatch(user -> techTeamLeadId.equals(jobRoleId(user)));
		assertThat(userIdentityRepository.count()).isZero();
	}

	@Test
	void secondRunSkipsWithoutChangingData() throws Exception {
		SeedSnapshot before = snapshot();

		seeder.run(new DefaultApplicationArguments());

		assertThat(snapshot()).isEqualTo(before);
	}

	private SeedSnapshot snapshot() {
		return new SeedSnapshot(teamSnapshots(), jobRoleSnapshots(), userSnapshots(), userIdentityRepository.count());
	}

	private List<TeamSnapshot> teamSnapshots() {
		return teamRepository.findAll().stream()
				.map(team -> new TeamSnapshot(team.getId(), team.getName(), team.getColour()))
				.sorted(Comparator.comparing(TeamSnapshot::name))
				.toList();
	}

	private List<JobRoleSnapshot> jobRoleSnapshots() {
		return jobRoleRepository.findAll().stream()
				.map(role -> new JobRoleSnapshot(role.getId(), role.getName()))
				.sorted(Comparator.comparing(JobRoleSnapshot::name))
				.toList();
	}

	private List<UserSnapshot> userSnapshots() {
		return userRepository.findAll().stream()
				.map(user -> new UserSnapshot(
						user.getId(),
						user.getFullName(),
						user.getEmail().value(),
						user.getManagerId(),
						user.getTeamId(),
						jobRoleId(user),
						user.getRoles()))
				.sorted(Comparator.comparing(UserSnapshot::email))
				.toList();
	}

	private Team team(String name) {
		return teamRepository.findAll().stream()
				.filter(team -> team.getName().equals(name))
				.findFirst()
				.orElseThrow();
	}

	private JobRole jobRole(String name) {
		return jobRoleRepository.findAll().stream()
				.filter(role -> role.getName().equals(name))
				.findFirst()
				.orElseThrow();
	}

	private User user(String email) {
		return userRepository.findByEmail(EmailAddress.of(email)).orElseThrow();
	}

	private static UUID jobRoleId(User user) {
		return user.getJobRole() == null ? null : user.getJobRole().getId();
	}

	private record TeamSnapshot(UUID id, String name, String colour) {
	}

	private record JobRoleSnapshot(UUID id, String name) {
	}

	private record UserSnapshot(
			UUID id,
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			Set<UserRole> roles) {
	}

	private record SeedSnapshot(
			List<TeamSnapshot> teams,
			List<JobRoleSnapshot> jobRoles,
			List<UserSnapshot> users,
			long userIdentityCount) {
	}
}

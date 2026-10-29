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
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest(properties = "app.dev-data.enabled=true")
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

	@Autowired
	private ApplicationSetupRepository setupRepository;

	@Test
	void seedsApprovedDevelopmentOrganisation() {
		assertThat(revision()).isEqualTo(1);
		assertThat(teamSnapshots()).containsExactly(
				new TeamSnapshot(team("Team A").getId(), "Team A", "#2563eb"),
				new TeamSnapshot(team("Team B").getId(), "Team B", "#16a34a"),
				new TeamSnapshot(team("Team C").getId(), "Team C", "#d97706"));
		assertThat(jobRoleSnapshots()).extracting(JobRoleSnapshot::name)
				.containsExactly(
						"CEO",
						"CPO",
						"CTO",
						"Engineer",
						"Engineering Manager",
						"Principal Product Manager",
						"Product Manager",
						"Senior Product Manager",
						"Tech Team Lead");
		assertThat(userSnapshots()).hasSize(39);

		User jamie = user("jamie.rivera@example.test");
		User alex = user("alex.morgan@example.test");
		User robin = user("robin.bennett@example.test");
		User sam = user("sam.taylor@example.test");
		User jordan = user("jordan.lee@example.test");
		Team teamA = team("Team A");
		Team teamB = team("Team B");

		assertThat(jamie.getFullName()).isEqualTo("Jamie Rivera");
		assertThat(jamie.getManagerId()).isNull();
		assertThat(jamie.getTeamId()).isNull();
		assertThat(jamie.getJobRole().getName()).isEqualTo("CEO");

		assertThat(alex.getFullName()).isEqualTo("Alex Morgan");
		assertThat(alex.getManagerId()).isEqualTo(jamie.getId());
		assertThat(alex.getTeamId()).isNull();
		assertThat(alex.getJobRole().getName()).isEqualTo("CTO");
		assertThat(alex.getRoles()).containsExactly(UserRole.USER);

		assertThat(robin.getFullName()).isEqualTo("Robin Bennett");
		assertThat(robin.getManagerId()).isEqualTo(jamie.getId());
		assertThat(robin.getTeamId()).isNull();
		assertThat(robin.getJobRole().getName()).isEqualTo("CPO");

		assertReports("jamie.rivera@example.test", List.of(
				new Report("Alex Morgan", "alex.morgan@example.test", "CTO"),
				new Report("Robin Bennett", "robin.bennett@example.test", "CPO")));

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

		assertBranch("sam.taylor@example.test", "Team A", List.of(
				new Report("Priya Shah", "priya.shah@example.test", "Tech Team Lead"),
				new Report("Marcus Chen", "marcus.chen@example.test", "Tech Team Lead")));
		assertBranch("jordan.lee@example.test", "Team B", List.of(
				new Report("Elena Garcia", "elena.garcia@example.test", "Tech Team Lead"),
				new Report("Noah Williams", "noah.williams@example.test", "Tech Team Lead")));

		assertBranch("priya.shah@example.test", "Team A", List.of(
				new Report("Aisha Patel", "aisha.patel@example.test", "Engineer"),
				new Report("Ben Carter", "ben.carter@example.test", "Engineer"),
				new Report("Chloe Martin", "chloe.martin@example.test", "Engineer")));
		assertBranch("marcus.chen@example.test", "Team A", List.of(
				new Report("Daniel Kim", "daniel.kim@example.test", "Engineer"),
				new Report("Eva Brown", "eva.brown@example.test", "Engineer"),
				new Report("Felix Johnson", "felix.johnson@example.test", "Engineer")));
		assertBranch("elena.garcia@example.test", "Team B", List.of(
				new Report("Grace Wilson", "grace.wilson@example.test", "Engineer"),
				new Report("Hugo Silva", "hugo.silva@example.test", "Engineer"),
				new Report("Isla Thompson", "isla.thompson@example.test", "Engineer")));
		assertBranch("noah.williams@example.test", "Team B", List.of(
				new Report("Jack Robinson", "jack.robinson@example.test", "Engineer"),
				new Report("Kira Ahmed", "kira.ahmed@example.test", "Engineer"),
				new Report("Liam Davis", "liam.davis@example.test", "Engineer")));

		assertReports("robin.bennett@example.test", List.of(
				new Report("Taylor Brooks", "taylor.brooks@example.test", "Principal Product Manager"),
				new Report("Morgan Reed", "morgan.reed@example.test", "Principal Product Manager")));
		assertReports("taylor.brooks@example.test", List.of(
				new Report("Casey Nguyen", "casey.nguyen@example.test", "Senior Product Manager"),
				new Report("Riley Cooper", "riley.cooper@example.test", "Senior Product Manager")));
		assertReports("morgan.reed@example.test", List.of(
				new Report("Avery Singh", "avery.singh@example.test", "Senior Product Manager"),
				new Report("Cameron Price", "cameron.price@example.test", "Senior Product Manager")));
		assertReports("casey.nguyen@example.test", List.of(
				new Report("Maya Lewis", "maya.lewis@example.test", "Product Manager"),
				new Report("Leo Walker", "leo.walker@example.test", "Product Manager"),
				new Report("Nina Scott", "nina.scott@example.test", "Product Manager")));
		assertReports("riley.cooper@example.test", List.of(
				new Report("Owen Hall", "owen.hall@example.test", "Product Manager"),
				new Report("Sofia Young", "sofia.young@example.test", "Product Manager"),
				new Report("Ethan King", "ethan.king@example.test", "Product Manager")));
		assertReports("avery.singh@example.test", List.of(
				new Report("Zoe Baker", "zoe.baker@example.test", "Product Manager"),
				new Report("Lucas Green", "lucas.green@example.test", "Product Manager"),
				new Report("Amara Nelson", "amara.nelson@example.test", "Product Manager")));
		assertReports("cameron.price@example.test", List.of(
				new Report("Milo Adams", "milo.adams@example.test", "Product Manager"),
				new Report("Layla Evans", "layla.evans@example.test", "Product Manager"),
				new Report("Theo Turner", "theo.turner@example.test", "Product Manager")));

		assertProductTeam("Team A", Set.of(
				"riley.cooper@example.test", "cameron.price@example.test", "ethan.king@example.test",
				"amara.nelson@example.test", "sofia.young@example.test", "theo.turner@example.test"));
		assertProductTeam("Team B", Set.of(
				"taylor.brooks@example.test", "avery.singh@example.test", "nina.scott@example.test",
				"owen.hall@example.test", "zoe.baker@example.test", "milo.adams@example.test"));
		assertProductTeam("Team C", Set.of(
				"morgan.reed@example.test", "casey.nguyen@example.test", "maya.lewis@example.test",
				"leo.walker@example.test", "lucas.green@example.test", "layla.evans@example.test"));
		assertThat(userIdentityRepository.count()).isZero();
	}

	@Test
	void secondRunSkipsWithoutChangingData() throws Exception {
		SeedSnapshot before = snapshot();
		long revisionBeforeSecondRun = revision();

		seeder.run(new DefaultApplicationArguments());

		assertThat(snapshot()).isEqualTo(before);
		assertThat(revision()).isEqualTo(revisionBeforeSecondRun);
	}

	private long revision() {
		return setupRepository.findSingleton().orElseThrow().getOrganisationRevision();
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

	private User user(String email) {
		return userRepository.findByEmail(EmailAddress.of(email)).orElseThrow();
	}

	private void assertBranch(String managerEmail, String teamName, List<Report> expectedReports) {
		UUID teamId = team(teamName).getId();
		assertReports(managerEmail, expectedReports);
		assertThat(expectedReports)
				.allSatisfy(expected -> assertThat(user(expected.email()).getTeamId()).isEqualTo(teamId));
	}

	private void assertReports(String managerEmail, List<Report> expectedReports) {
		User manager = user(managerEmail);

		assertThat(userRepository.findAll().stream()
				.filter(candidate -> manager.getId().equals(candidate.getManagerId()))
				.map(candidate -> new Report(
						candidate.getFullName(),
						candidate.getEmail().value(),
						candidate.getJobRole().getName()))
				.sorted(Comparator.comparing(Report::email))
				.toList())
				.containsExactlyElementsOf(expectedReports.stream()
						.sorted(Comparator.comparing(Report::email))
						.toList());
	}

	private void assertProductTeam(String teamName, Set<String> expectedEmails) {
		UUID teamId = team(teamName).getId();
		Set<String> productRoles = Set.of(
				"Principal Product Manager", "Senior Product Manager", "Product Manager");
		assertThat(userRepository.findAll().stream()
				.filter(candidate -> teamId.equals(candidate.getTeamId()))
				.filter(candidate -> productRoles.contains(candidate.getJobRole().getName()))
				.map(candidate -> candidate.getEmail().value())
				.toList())
				.containsExactlyInAnyOrderElementsOf(expectedEmails);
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

	private record Report(String fullName, String email, String jobRole) {
	}

	private record SeedSnapshot(
			List<TeamSnapshot> teams,
			List<JobRoleSnapshot> jobRoles,
			List<UserSnapshot> users,
			long userIdentityCount) {
	}
}

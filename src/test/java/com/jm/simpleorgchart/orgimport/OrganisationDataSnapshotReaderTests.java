package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, team_id = NULL, job_role_id = NULL WHERE id = 1",
		"DELETE FROM user_identity",
		"DELETE FROM app_user_role",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationDataSnapshotReaderTests extends PostgresIntegrationTest {

	@Autowired
	private OrganisationDataSnapshotReader reader;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired
	private jakarta.persistence.EntityManagerFactory entityManagerFactory;

	@Test
	void capturesOneRevisionWithEveryPortableOrganisationRecordAndNoIdentityModel() {
		Team platform = teamRepository.saveAndFlush(Team.create("Platform", "#123ABC"));
		Team operations = teamRepository.saveAndFlush(Team.create("Operations", "#FEDCBA"));
		JobRole engineer = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		JobRole analyst = jobRoleRepository.saveAndFlush(JobRole.create("Analyst"));
		User manager = userRepository.saveAndFlush(User.provision(
				"Provisioned Manager", EmailAddress.of("manager@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
		var vacant = positionRepository.saveAndFlush(com.jm.simpleorgchart.position.Position.create(null, null, analyst));
		var occupied = positionRepository.saveAndFlush(com.jm.simpleorgchart.position.Position.create(vacant.getId(), platform.getId(), engineer));
		User report = User.create("Complete Report", EmailAddress.of("report@example.com"), occupied.getId(),
				"Outside Partners", Set.of(UserRole.USER));
		report.completeProfile();
		report = userRepository.saveAndFlush(report);
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 37 WHERE id = 1");

		var statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
		statistics.clear();
		RevisionedOrganisationDataSnapshot captured = reader.read();
		assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(5);

		assertThat(captured.organisationRevision()).isEqualTo(37);
		assertThat(captured.snapshot().people()).containsExactlyInAnyOrder(
				new OrganisationDataSnapshot.PersonSnapshot(manager.getId(), "Provisioned Manager",
						EmailAddress.of("manager@example.com"), null,
						Set.of(UserRole.USER, UserRole.ADMIN), UserOnboardingState.PROVISIONED),
				new OrganisationDataSnapshot.PersonSnapshot(report.getId(), "Complete Report",
						EmailAddress.of("report@example.com"),
						"Outside Partners", Set.of(UserRole.USER), UserOnboardingState.COMPLETE));
		assertThat(captured.snapshot().positions()).containsExactlyInAnyOrder(
				new OrganisationDataSnapshot.PositionSnapshot(vacant.getId(), analyst.getId(), null, null, null),
				new OrganisationDataSnapshot.PositionSnapshot(occupied.getId(), engineer.getId(), platform.getId(), vacant.getId(), report.getId()));
		assertThat(captured.snapshot().teams()).containsExactlyInAnyOrder(
				new OrganisationDataSnapshot.TeamSnapshot(platform.getId(), "Platform", "#123abc"),
				new OrganisationDataSnapshot.TeamSnapshot(operations.getId(), "Operations", "#fedcba"));
		assertThat(captured.snapshot().jobRoles()).containsExactlyInAnyOrder(
				new OrganisationDataSnapshot.JobRoleSnapshot(engineer.getId(), "Engineer"),
				new OrganisationDataSnapshot.JobRoleSnapshot(analyst.getId(), "Analyst"));
		assertThat(reader.currentRevision()).isEqualTo(37);
	}
}

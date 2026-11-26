package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;

@SpringBootTest
@Sql(statements = {
		"DELETE FROM app_user_role",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportSnapshotReaderTests extends PostgresIntegrationTest {

	@Autowired
	private UserImportSnapshotReader reader;

	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void readsEveryImportProjectionWithTheCapturedOrganisationRevision() {
		SnapshotFixture fixture = transaction().execute(status -> createFixture());
		RevisionedUserImportSnapshot result = transaction().execute(status -> {
			RevisionedUserImportSnapshot snapshot = reader.read();
			entityManager.clear();
			return snapshot;
		});

		List<ImportUserSnapshot> expectedUsers = List.of(
				new ImportUserSnapshot(fixture.managerId(), "Provisioned Manager", EmailAddress.of("manager@example.com"), null, null, Set.of(UserRole.USER, UserRole.ADMIN), UserOnboardingState.PROVISIONED),
				new ImportUserSnapshot(fixture.reportId(), "Complete Report", EmailAddress.of("report@example.com"), ImportTestFixtures.positionId(fixture.reportId()), "Outside Partners", Set.of(UserRole.USER), UserOnboardingState.COMPLETE))
				.stream()
				.sorted(Comparator.comparing(ImportUserSnapshot::id))
				.toList();
		List<ImportTeamSnapshot> expectedTeams = List.of(
				new ImportTeamSnapshot(fixture.platformId(), "Platform", "#123abc"),
				new ImportTeamSnapshot(fixture.operationsId(), "Operations", "#fedcba"))
				.stream()
				.sorted(Comparator.comparing(ImportTeamSnapshot::id))
				.toList();
		List<ImportJobRoleSnapshot> expectedJobRoles = List.of(
				new ImportJobRoleSnapshot(fixture.engineerId(), "Engineer"),
				new ImportJobRoleSnapshot(fixture.analystId(), "Analyst"))
				.stream()
				.sorted(Comparator.comparing(ImportJobRoleSnapshot::id))
				.toList();

		assertThat(result.organisationRevision()).isEqualTo(37);
		assertThat(result.snapshot().users()).containsExactlyElementsOf(expectedUsers);
		assertThat(result.snapshot().positions()).hasSize(2);
		assertThat(result.snapshot().teams()).containsExactlyElementsOf(expectedTeams);
		assertThat(result.snapshot().jobRoles()).containsExactlyElementsOf(expectedJobRoles);
	}

	@Test
	void returnedSnapshotRemainsAtItsCapturedRevision() {
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 41 WHERE id = 1");
		RevisionedUserImportSnapshot captured = reader.read();

		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 42 WHERE id = 1");

		assertThat(captured.organisationRevision()).isEqualTo(41);
		assertThat(captured.snapshot()).isEqualTo(new UserImportSnapshot(List.of(), List.of(), List.of(), List.of()));
		assertThat(reader.currentRevision()).isEqualTo(42);
	}

	@Test
	void revisionedSnapshotRejectsANegativeRevision() {
		UserImportSnapshot snapshot = new UserImportSnapshot(List.of(), List.of(), List.of(), List.of());

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new RevisionedUserImportSnapshot(-1, snapshot))
				.withMessage("Organisation revision must not be negative");
	}

	@Test
	void projectsEntityStateWithoutRepositoryAccessOrIdentifierAllocation() {
		Team platform = Team.create(" Platform ", "#123ABC");
		JobRole engineer = JobRole.create(" Engineer ");
		User manager = User.provision("Manager", EmailAddress.of("manager@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN));
		Position managerPosition = Position.create(null, null, engineer);
		Position reportPosition = Position.create(managerPosition.getId(), platform.getId(), engineer);
		User report = User.create("Report", EmailAddress.of("report@example.com"), reportPosition.getId(), "Outside Partners", Set.of(UserRole.USER));
		report.completeProfile();

		UserImportSnapshot result = UserImportSnapshotProjector.project(
				List.of(manager, report), List.of(managerPosition, reportPosition), List.of(platform), List.of(engineer));

		assertThat(result.users()).containsExactly(
				new ImportUserSnapshot(manager.getId(), "Manager", EmailAddress.of("manager@example.com"), null, null, Set.of(UserRole.USER, UserRole.ADMIN), UserOnboardingState.PROVISIONED),
				new ImportUserSnapshot(report.getId(), "Report", EmailAddress.of("report@example.com"), report.getPositionId(), "Outside Partners", Set.of(UserRole.USER), UserOnboardingState.COMPLETE));
		assertThat(result.positions()).containsExactly(new ImportPositionSnapshot(managerPosition.getId(), null, null, engineer.getId()), new ImportPositionSnapshot(reportPosition.getId(), managerPosition.getId(), platform.getId(), engineer.getId()));
		assertThat(result.teams()).containsExactly(new ImportTeamSnapshot(platform.getId(), "Platform", "#123abc"));
		assertThat(result.jobRoles()).containsExactly(new ImportJobRoleSnapshot(engineer.getId(), "Engineer"));
	}

	private SnapshotFixture createFixture() {
		Team platform = teamRepository.save(Team.create("Platform", "#123ABC"));
		Team operations = teamRepository.save(Team.create("Operations", "#FEDCBA"));
		JobRole engineer = jobRoleRepository.save(JobRole.create("Engineer"));
		JobRole analyst = jobRoleRepository.save(JobRole.create("Analyst"));
		User manager = userRepository.save(User.provision(
				"Provisioned Manager",
				EmailAddress.of("manager@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
		Position managerPosition = positionRepository.saveAndFlush(Position.create(null, null, engineer));
		User report = ImportTestFixtures.createUser(positionRepository,
				"Complete Report",
				EmailAddress.of("report@example.com"),
				ImportTestFixtures.positionId(managerPosition.getId()),
				platform.getId(),
				engineer,
				"Outside Partners",
				Set.of(UserRole.USER));
		report.completeProfile();
		report = userRepository.save(report);
		jdbcTemplate.update("UPDATE application_setup SET organisation_revision = 37 WHERE id = 1");
		return new SnapshotFixture(
				manager.getId(), report.getId(), platform.getId(), operations.getId(), engineer.getId(), analyst.getId());
	}

	private TransactionTemplate transaction() {
		return new TransactionTemplate(transactionManager);
	}

	private record SnapshotFixture(
			UUID managerId,
			UUID reportId,
			UUID platformId,
			UUID operationsId,
			UUID engineerId,
			UUID analystId) {
	}
}

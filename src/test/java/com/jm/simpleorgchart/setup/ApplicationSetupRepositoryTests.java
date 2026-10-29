package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class ApplicationSetupRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private ApplicationSetupRepository repository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private DataSource dataSource;

	@Test
	void freshDatabaseContainsOneUnclaimedSetupRow() {
		ApplicationSetup setup = repository.findSingleton().orElseThrow();

		assertThat(repository.count()).isEqualTo(1);
		assertThat(setup.getId()).isEqualTo(1);
		assertThat(setup.getStep()).isEqualTo(SetupStep.UNCLAIMED);
		assertThat(setup.getOrganisationRevision()).isZero();
		assertThat(setup.getOwnerUserId()).isNull();
		assertThat(setup.getJobRoleId()).isNull();
		assertThat(setup.getTeamId()).isNull();
	}

	@Test
	void singletonLookupDeclaresAPessimisticWriteLock() throws Exception {
		Method method = ApplicationSetupRepository.class.getMethod("findSingletonForUpdate");
		Lock lock = AnnotatedElementUtils.findMergedAnnotation(method, Lock.class);

		assertThat(lock).isNotNull();
		assertThat(lock.value()).isEqualTo(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
		assertThat(repository.findSingletonForUpdate()).isPresent();
	}

	@Test
	void databaseRejectsAnotherSingleton() {
		assertThatThrownBy(() -> entityManager.createNativeQuery(
				"INSERT INTO application_setup (id, step) VALUES (2, 'UNCLAIMED')").executeUpdate())
				.isInstanceOf(RuntimeException.class);
	}

	@Test
	void databaseRejectsUnknownStep() {
		assertThatThrownBy(() -> entityManager.createNativeQuery(
				"UPDATE application_setup SET step = 'UNKNOWN' WHERE id = 1").executeUpdate())
				.isInstanceOf(RuntimeException.class);
	}

	@Test
	void databaseRejectsNegativeOrganisationRevision() {
		assertThatThrownBy(() -> entityManager.createNativeQuery(
				"UPDATE application_setup SET organisation_revision = -1 WHERE id = 1").executeUpdate())
				.isInstanceOf(RuntimeException.class);
	}

	@Test
	void completedReferencesAreClearedWhenReferencedDataIsDeleted() {
		User owner = userRepository.saveAndFlush(User.provision(
				"Setup Owner", EmailAddress.of("owner@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123abc"));
		entityManager.createNativeQuery("""
				UPDATE application_setup
				SET owner_user_id = :ownerId, step = 'COMPLETE', job_role_id = :jobRoleId, team_id = :teamId
				WHERE id = 1
				""")
				.setParameter("ownerId", owner.getId())
				.setParameter("jobRoleId", jobRole.getId())
				.setParameter("teamId", team.getId())
				.executeUpdate();

		userRepository.delete(owner);
		jobRoleRepository.delete(jobRole);
		teamRepository.delete(team);
		entityManager.flush();
		entityManager.clear();

		ApplicationSetup setup = repository.findSingleton().orElseThrow();
		assertThat(setup.getStep()).isEqualTo(SetupStep.COMPLETE);
		assertThat(setup.getOwnerUserId()).isNull();
		assertThat(setup.getJobRoleId()).isNull();
		assertThat(setup.getTeamId()).isNull();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void migrationMarksTheLowestExistingAdministratorAsCompleteOwner() {
		String schema = "setup_upgrade_" + UUID.randomUUID().toString().replace("-", "");
		JdbcTemplate jdbc = new JdbcTemplate(dataSource);
		try {
			Flyway.configure()
					.dataSource(dataSource)
					.schemas(schema)
					.defaultSchema(schema)
					.target(MigrationVersion.fromVersion("1"))
					.load()
					.migrate();
			UUID higherAdminId = UUID.fromString("ffffffff-ffff-7fff-8000-000000000002");
			UUID lowerAdminId = UUID.fromString("00000000-0000-7000-8000-000000000001");
			insertAdmin(jdbc, schema, higherAdminId, "higher@example.com");
			insertAdmin(jdbc, schema, lowerAdminId, "lower@example.com");

			Flyway.configure()
					.dataSource(dataSource)
					.schemas(schema)
					.defaultSchema(schema)
					.target(MigrationVersion.fromVersion("2"))
					.load()
					.migrate();

			assertThat(jdbc.queryForObject(
					"SELECT owner_user_id FROM " + schema + ".application_setup WHERE id = 1", UUID.class))
					.isEqualTo(lowerAdminId);
			assertThat(jdbc.queryForObject(
					"SELECT step FROM " + schema + ".application_setup WHERE id = 1", String.class))
					.isEqualTo("COMPLETE");
			assertThat(jdbc.queryForObject(
					"SELECT organisation_revision FROM " + schema + ".application_setup WHERE id = 1", Long.class))
					.isZero();
		}
		finally {
			jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
		}
	}

	private static void insertAdmin(JdbcTemplate jdbc, String schema, UUID id, String email) {
		jdbc.update("INSERT INTO " + schema
				+ ".app_user (id, full_name, email, onboarding_state) VALUES (?, ?, ?, 'PROVISIONED')",
				id, "Existing Admin", email);
		jdbc.update("INSERT INTO " + schema + ".app_user_role (user_id, role) VALUES (?, 'ADMIN')", id);
	}
}

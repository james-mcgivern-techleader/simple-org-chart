package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.Set;

import jakarta.persistence.EntityManager;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.Lock;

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
	private Flyway flyway;

	@Test
	void databaseIsCreatedBySingleVersionOneBaseline() {
		assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
		assertThat(flyway.info().applied()).hasSize(1);
	}

	@Test
	void baselineCreatesOnlyMinimalReceiptColumnsWithoutForeignKeys() {
		assertThat(entityManager.createNativeQuery("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'user_import_confirmation_receipt'
				""", String.class).getResultList()).containsExactlyInAnyOrder(
				"actor_id", "idempotency_key", "request_fingerprint", "preview_id", "created_users",
				"updated_users", "created_job_roles", "created_teams", "organisation_revision", "created_at");
		assertThat(entityManager.createNativeQuery("""
				SELECT constraint_name FROM information_schema.table_constraints
				WHERE table_schema = 'public' AND table_name = 'user_import_confirmation_receipt'
				AND constraint_type = 'FOREIGN KEY'
				""", String.class).getResultList()).isEmpty();
		assertThat(entityManager.createNativeQuery("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'user_import_confirmation_receipt'
				AND is_nullable = 'YES'
				""", String.class).getResultList()).isEmpty();
		assertThat(entityManager.createNativeQuery("""
				SELECT data_type FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'user_import_confirmation_receipt'
				AND column_name = 'created_at'
				""", String.class).getSingleResult()).isEqualTo("timestamp with time zone");
	}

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
	void singletonSnapshotLookupDeclaresAPessimisticReadLock() throws Exception {
		Method method = ApplicationSetupRepository.class.getMethod("findSingletonForSnapshot");
		Lock lock = AnnotatedElementUtils.findMergedAnnotation(method, Lock.class);

		assertThat(lock).isNotNull();
		assertThat(lock.value()).isEqualTo(jakarta.persistence.LockModeType.PESSIMISTIC_READ);
		assertThat(repository.findSingletonForSnapshot()).isPresent();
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
	void completedProvenanceSurvivesDeletionOfOriginalLiveData() {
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
		assertThat(setup.getOwnerUserId()).isEqualTo(owner.getId());
		assertThat(setup.getJobRoleId()).isEqualTo(jobRole.getId());
		assertThat(setup.getTeamId()).isEqualTo(team.getId());
	}

}

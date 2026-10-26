package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class UserRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private UserRepository repository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcClient jdbcClient;

	@Test
	void persistsAndRestoresUserDomainValues() {
		User manager = repository.saveAndFlush(user("manager@example.com"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Principal Engineer"));
		User user = User.create(
				"Ada Lovelace",
				EmailAddress.of(" Ada.Lovelace@Example.COM "),
				manager.getId(),
				team.getId(),
				jobRole,
				"  External Partners Ltd  ",
				Set.of(UserRole.USER, UserRole.ADMIN));

		repository.saveAndFlush(user);
		entityManager.clear();
		User restored = repository.findById(user.getId()).orElseThrow();

		assertThat(restored.getId().version()).isEqualTo(7);
		assertThat(restored.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(restored.getEmail()).isEqualTo(EmailAddress.of("ada.lovelace@example.com"));
		assertThat(restored.getEmail().value()).isEqualTo("ada.lovelace@example.com");
		assertThat(restored.getManagerId()).isEqualTo(manager.getId());
		assertThat(restored.getTeamId()).isEqualTo(team.getId());
		assertThat(restored.getJobRole().getId()).isEqualTo(jobRole.getId());
		assertThat(restored.getJobRole().getName()).isEqualTo("Principal Engineer");
		assertThat(restored.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(restored.getSupplierName()).isEqualTo("External Partners Ltd");
		assertThat(restored.isContractor()).isTrue();
		assertThat(jdbcClient.sql("SELECT supplier_name FROM app_user WHERE id = :id")
				.param("id", user.getId())
				.query(String.class)
				.single()).isEqualTo("External Partners Ltd");
		assertThat(jdbcClient.sql("SELECT role FROM app_user_role WHERE user_id = :id")
				.param("id", user.getId())
				.query(String.class)
				.list()).containsExactlyInAnyOrder("USER", "ADMIN");
	}

	@Test
	void preservesNullableRelationships() {
		User user = repository.saveAndFlush(user("grace@example.com"));
		entityManager.clear();

		User restored = repository.findById(user.getId()).orElseThrow();

		assertThat(restored.getManagerId()).isNull();
		assertThat(restored.getTeamId()).isNull();
		assertThat(restored.getJobRole()).isNull();
	}

	@Test
	void newUsersRemainProfileIncompleteAfterAdministratorEdits() {
		User user = user("person@example.com");

		assertThat(user.getProfileCompletedAt()).isNull();
		assertThat(user.isProfileComplete()).isFalse();

		user.replaceDetails(
				"Updated by administrator",
				EmailAddress.of("updated@example.com"),
				null,
				null,
				null,
				Set.of(UserRole.USER));

		assertThat(user.getProfileCompletedAt()).isNull();
		assertThat(user.isProfileComplete()).isFalse();
	}

	@Test
	void preservesTheFirstProfileCompletionAcrossLaterCompletionAndAdministratorEdits() {
		Instant firstCompletion = Instant.parse("2026-10-26T10:00:00Z");
		Instant laterCompletion = Instant.parse("2026-10-27T10:00:00Z");
		User user = user("person@example.com");

		user.completeProfile(firstCompletion);
		user.completeProfile(laterCompletion);
		user.replaceDetails(
				"Updated by administrator",
				EmailAddress.of("updated@example.com"),
				null,
				null,
				null,
				Set.of(UserRole.USER));

		assertThat(user.isProfileComplete()).isTrue();
		assertThat(user.getProfileCompletedAt()).isEqualTo(firstCompletion);
	}

	@Test
	void persistsAndRestoresProfileCompletionInstant() {
		Instant completedAt = Instant.parse("2026-10-26T10:00:00.123456Z");
		User user = user("person@example.com");
		user.completeProfile(completedAt);

		repository.saveAndFlush(user);
		entityManager.clear();

		User restored = repository.findById(user.getId()).orElseThrow();
		assertThat(restored.getProfileCompletedAt()).isEqualTo(completedAt);
		assertThat(restored.isProfileComplete()).isTrue();
		assertThat(jdbcClient.sql("SELECT profile_completed_at FROM app_user WHERE id = :id")
				.param("id", user.getId())
				.query(Instant.class)
				.single()).isEqualTo(completedAt);
	}

	@Test
	void listsUsersInIdentifierOrder() {
		repository.saveAllAndFlush(List.of(
				user("first@example.com"),
				user("second@example.com"),
				user("third@example.com")));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(User::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void findsRootsAndDirectReportsInIdentifierOrder() {
		User firstRoot = user("first-root@example.com");
		User secondRoot = user("second-root@example.com");
		User firstReport = user("First Report", "first-report@example.com", firstRoot.getId());
		User secondReport = user("Second Report", "second-report@example.com", firstRoot.getId());
		repository.saveAllAndFlush(List.of(firstRoot, secondRoot, firstReport, secondReport));

		assertThat(repository.findAllByManagerIdIsNullOrderByIdAsc())
				.extracting(User::getId)
				.containsExactlyInAnyOrder(firstRoot.getId(), secondRoot.getId())
				.isSortedAccordingTo(Comparator.naturalOrder());
		assertThat(repository.findAllByManagerIdOrderByIdAsc(firstRoot.getId()))
				.extracting(User::getId)
				.containsExactlyInAnyOrder(firstReport.getId(), secondReport.getId())
				.isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void countsDirectReportsOnlyForRequestedManagers() {
		User manager = user("manager@example.com");
		User secondManager = user("second-manager@example.com");
		User outsideManager = user("outside-manager@example.com");
		User report = user("Report", "report@example.com", manager.getId());
		User secondReport = user("Second Report", "second-report@example.com", manager.getId());
		User nestedReport = user("Nested", "nested@example.com", report.getId());
		User outsideReport = user("Outside", "outside@example.com", outsideManager.getId());
		repository.saveAllAndFlush(List.of(
				manager, secondManager, outsideManager, report, secondReport, nestedReport, outsideReport));

		Map<UUID, Long> counts = repository.countReportsByManagerIds(Set.of(
				manager.getId(), secondManager.getId(), report.getId())).stream()
				.collect(Collectors.toMap(
						UserRepository.ReportCount::getManagerId,
						UserRepository.ReportCount::getReportCount));

		assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.of(
				manager.getId(), 2L,
				report.getId(), 1L));
	}

	@Test
	void searchesFullNamesCaseInsensitivelyInDeterministicOrder() {
		repository.saveAllAndFlush(List.of(
				user("Alison Smith", "zeta@example.com"),
				user("Malison Jones", "malison@example.com"),
				user("alison smith", "alpha@example.com"),
				user("Grace Hopper", "grace@example.com")));

		List<String> emails = repository.searchByFullName(UserSearchQuery.of("ALI").escapedLikeValue())
				.stream()
				.map(user -> user.getEmail().value())
				.toList();

		assertThat(emails).containsExactly(
				"alpha@example.com",
				"zeta@example.com",
				"malison@example.com");
	}

	@Test
	void preservesTrailingWhitespaceInFullNameSearch() {
		repository.saveAllAndFlush(List.of(
				user("Li Wei", "li@example.com"),
				user("Alison Smith", "alison@example.com")));

		List<String> names = repository.searchByFullName(UserSearchQuery.of("Li ").escapedLikeValue())
				.stream()
				.map(User::getFullName)
				.toList();

		assertThat(names).containsExactly("Li Wei");
	}

	@Test
	void treatsLikeControlCharactersAsLiteralSearchText() {
		repository.saveAllAndFlush(List.of(
				user("Team 100% Lead", "percent@example.com"),
				user("Under_score Lead", "underscore@example.com"),
				user("Bang! Lead", "bang@example.com"),
				user("Ordinary Lead", "ordinary@example.com")));

		assertThat(repository.searchByFullName(UserSearchQuery.of("100%").escapedLikeValue()))
				.extracting(User::getFullName)
				.containsExactly("Team 100% Lead");
		assertThat(repository.searchByFullName(UserSearchQuery.of("r_s").escapedLikeValue()))
				.extracting(User::getFullName)
				.containsExactly("Under_score Lead");
		assertThat(repository.searchByFullName(UserSearchQuery.of("ng!").escapedLikeValue()))
				.extracting(User::getFullName)
				.containsExactly("Bang! Lead");
	}

	@Test
	void returnsNoFullNameMatches() {
		repository.saveAndFlush(user("Ada Lovelace", "ada@example.com"));

		assertThat(repository.searchByFullName(UserSearchQuery.of("Grace").escapedLikeValue())).isEmpty();
	}

	@Test
	void replacesMutableDetailsWithoutChangingIdentifier() {
		User user = repository.saveAndFlush(user("before@example.com"));
		User manager = repository.saveAndFlush(user("manager@example.com"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Manager"));
		UUID id = user.getId();

		user.replaceDetails(
				"Updated Name",
				EmailAddress.of("after@example.com"),
				manager.getId(),
				team.getId(),
				jobRole,
				"  External Partners Ltd  ",
				Set.of(UserRole.USER, UserRole.ADMIN));
		repository.flush();
		entityManager.clear();
		User restored = repository.findById(id).orElseThrow();

		assertThat(restored.getId()).isEqualTo(id);
		assertThat(restored.getFullName()).isEqualTo("Updated Name");
		assertThat(restored.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
		assertThat(restored.getManagerId()).isEqualTo(manager.getId());
		assertThat(restored.getTeamId()).isEqualTo(team.getId());
		assertThat(restored.getJobRole().getId()).isEqualTo(jobRole.getId());
		assertThat(restored.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(restored.getSupplierName()).isEqualTo("External Partners Ltd");
		assertThat(restored.isContractor()).isTrue();

		restored.replaceDetails(
				"Updated Name",
				EmailAddress.of("after@example.com"),
				manager.getId(),
				team.getId(),
				jobRole,
				"   ",
				Set.of(UserRole.USER, UserRole.ADMIN));
		repository.flush();
		entityManager.clear();
		User cleared = repository.findById(id).orElseThrow();

		assertThat(cleared.getSupplierName()).isNull();
		assertThat(cleared.isContractor()).isFalse();
		assertThat(jdbcClient.sql("SELECT supplier_name IS NULL FROM app_user WHERE id = :id")
				.param("id", id)
				.query(Boolean.class)
				.single()).isTrue();
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateEmail() {
		repository.saveAndFlush(user("duplicate@example.com"));

		assertThatThrownBy(() -> repository.saveAndFlush(user(" DUPLICATE@EXAMPLE.COM ")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsUnknownManagerReference() {
		User user = User.create(
				"Missing Manager",
				EmailAddress.of("missing-manager@example.com"),
				UUID.randomUUID(),
				null,
				null,
				Set.of(UserRole.USER));

		assertThatThrownBy(() -> repository.saveAndFlush(user))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_manager")).isTrue());
	}

	@Test
	void databaseRejectsUnknownTeamReference() {
		User user = User.create(
				"Missing Team",
				EmailAddress.of("missing-team@example.com"),
				null,
				UUID.randomUUID(),
				null,
				Set.of(UserRole.USER));

		assertThatThrownBy(() -> repository.saveAndFlush(user))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_team")).isTrue());
	}

	@Test
	void reportsManagerAndTeamUsage() {
		User manager = repository.saveAndFlush(user("manager@example.com"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		repository.saveAndFlush(User.create(
				"Report",
				EmailAddress.of("report@example.com"),
				manager.getId(),
				team.getId(),
				null,
				Set.of(UserRole.USER)));

		assertThat(repository.existsByManagerId(manager.getId())).isTrue();
		assertThat(repository.existsByManagerId(UUID.randomUUID())).isFalse();
		assertThat(repository.existsByTeamId(team.getId())).isTrue();
		assertThat(repository.existsByTeamId(UUID.randomUUID())).isFalse();
	}

	@Test
	void databaseRejectsDeletingReferencedManager() {
		User manager = repository.saveAndFlush(user("manager@example.com"));
		repository.saveAndFlush(user("Report", "report@example.com", manager.getId()));

		repository.delete(manager);

		assertThatThrownBy(repository::flush)
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_manager")).isTrue());
	}

	@Test
	void databaseRejectsDeletingAssignedTeam() {
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		repository.saveAndFlush(User.create(
				"Team Member",
				EmailAddress.of("member@example.com"),
				null,
				team.getId(),
				null,
				Set.of(UserRole.USER)));

		teamRepository.delete(team);

		assertThatThrownBy(teamRepository::flush)
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_team")).isTrue());
	}

	@Test
	void cascadesRoleDeletion() {
		User user = repository.saveAndFlush(user("delete@example.com"));

		repository.deleteById(user.getId());
		repository.flush();

		assertThat(entityManager.createNativeQuery("SELECT COUNT(*) FROM app_user_role WHERE user_id = :id")
				.setParameter("id", user.getId())
				.getSingleResult()).isEqualTo(0L);
	}

	private static User user(String email) {
		return user("Example User", email);
	}

	private static User user(String fullName, String email) {
		return user(fullName, email, null);
	}

	private static User user(String fullName, String email, UUID managerId) {
		return User.create(fullName, EmailAddress.of(email), managerId, null, null, Set.of(UserRole.USER));
	}

	private static boolean causeContains(Throwable throwable, String value) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}
}

package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
	void provisionedUsersMayPersistWithoutAJobRole() {
		User user = repository.saveAndFlush(User.provision(
				"Grace Hopper",
				EmailAddress.of("grace@example.com"),
				Set.of(UserRole.USER)));
		entityManager.clear();

		User restored = repository.findById(user.getId()).orElseThrow();

		assertThat(restored.getManagerId()).isNull();
		assertThat(restored.getTeamId()).isNull();
		assertThat(restored.getJobRole()).isNull();
		assertThat(restored.getOnboardingState()).isEqualTo(UserOnboardingState.PROVISIONED);
		assertThat(restored.isProfileComplete()).isFalse();
	}

	@Test
	void manualUsersStartProfilePendingAndAdministratorEditsPreserveState() {
		User user = user("person@example.com");
		JobRole replacementRole = jobRoleRepository.saveAndFlush(JobRole.create("Replacement Role"));

		assertThat(user.getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(user.isProfileComplete()).isFalse();

		user.replaceDetails(
				"Updated by administrator",
				EmailAddress.of("updated@example.com"),
				null,
				null,
				replacementRole,
				Set.of(UserRole.USER));

		assertThat(user.getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(user.isProfileComplete()).isFalse();
	}

	@Test
	void completionTransitionsBothIncompleteStatesAndIsIdempotent() {
		User manual = user("manual@example.com");
		User provisioned = User.provision("Provisioned", EmailAddress.of("provisioned@example.com"),
				Set.of(UserRole.USER));
		JobRole provisionedRole = jobRoleRepository.saveAndFlush(JobRole.create("Provisioned Role"));

		manual.completeProfile();
		manual.completeProfile();
		provisioned.replaceProfile("Provisioned", null, null, provisionedRole);
		provisioned.completeProfile();

		assertThat(manual.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
		assertThat(manual.isProfileComplete()).isTrue();
		assertThat(provisioned.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
		assertThat(provisioned.isProfileComplete()).isTrue();
	}

	@Test
	void provisionedUsersCannotCompleteWithoutAJobRole() {
		User provisioned = User.provision("Provisioned", EmailAddress.of("provisioned@example.com"),
				Set.of(UserRole.USER));

		assertThatThrownBy(provisioned::completeProfile)
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Job role is required");
		assertThat(provisioned.getOnboardingState()).isEqualTo(UserOnboardingState.PROVISIONED);
	}

	@Test
	void persistsAndRestoresOnboardingState() {
		User user = user("person@example.com");
		user.completeProfile();

		repository.saveAndFlush(user);
		entityManager.clear();

		User restored = repository.findById(user.getId()).orElseThrow();
		assertThat(restored.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
		assertThat(restored.isProfileComplete()).isTrue();
		assertThat(jdbcClient.sql("SELECT onboarding_state FROM app_user WHERE id = :id")
				.param("id", user.getId())
				.query(String.class)
				.single()).isEqualTo("COMPLETE");
	}

	@Test
	void databaseRejectsNullRoleForProfilePendingAndCompleteUsers() {
		User pending = repository.saveAndFlush(user("pending@example.com"));
		User complete = user("complete@example.com");
		complete.completeProfile();
		repository.saveAndFlush(complete);

		assertThatThrownBy(() -> jdbcClient.sql("UPDATE app_user SET job_role_id = NULL WHERE id = :id")
				.param("id", pending.getId()).update())
				.satisfies(exception -> assertThat(causeContains(exception, "ck_app_user_job_role_required")).isTrue());
		assertThatThrownBy(() -> jdbcClient.sql("UPDATE app_user SET job_role_id = NULL WHERE id = :id")
				.param("id", complete.getId()).update())
				.satisfies(exception -> assertThat(causeContains(exception, "ck_app_user_job_role_required")).isTrue());
	}

	@Test
	void databaseRejectsUnknownOnboardingState() {
		User user = repository.saveAndFlush(user("person@example.com"));

		assertThatThrownBy(() -> jdbcClient.sql("UPDATE app_user SET onboarding_state = 'UNKNOWN' WHERE id = :id")
				.param("id", user.getId()).update())
				.satisfies(exception -> assertThat(causeContains(exception, "ck_app_user_onboarding_state")).isTrue());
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
	void pagesUsersAfterFilteringAndReportsTotals() {
		for (int index = 0; index < 27; index++) {
			repository.save(user("User %02d".formatted(index), "user%02d@example.com".formatted(index)));
		}
		repository.flush();

		UserListPage page = repository.findPage(listQuery(1, 25, "fullName", "asc", null, null, null));

		assertThat(page.users()).extracting(User::getFullName).containsExactly("User 25", "User 26");
		assertThat(page.page()).isEqualTo(1);
		assertThat(page.size()).isEqualTo(25);
		assertThat(page.totalElements()).isEqualTo(27);
		assertThat(page.totalPages()).isEqualTo(2);
	}

	@Test
	void sortsEveryDisplayedFieldAndKeepsMissingValuesLast() {
		Team alphaTeam = teamRepository.saveAndFlush(Team.create("Alpha Team", "#111111"));
		Team zuluTeam = teamRepository.saveAndFlush(Team.create("Zulu Team", "#222222"));
		JobRole alphaRole = jobRoleRepository.saveAndFlush(JobRole.create("Alpha Role"));
		JobRole zuluRole = jobRoleRepository.saveAndFlush(JobRole.create("Zulu Role"));
		User alpha = repository.save(User.create("Alpha", EmailAddress.of("zulu@example.com"), null,
				zuluTeam.getId(), zuluRole, "Zulu Supplier", Set.of(UserRole.USER, UserRole.ADMIN)));
		User beta = repository.save(User.create("Beta", EmailAddress.of("alpha@example.com"), null,
				alphaTeam.getId(), alphaRole, "Alpha Supplier", Set.of(UserRole.USER)));
		User missing = repository.save(User.provision("Missing", EmailAddress.of("middle@example.com"),
				Set.of(UserRole.USER)));
		repository.flush();

		assertOrder("fullName", "asc", alpha, beta, missing);
		assertOrder("fullName", "desc", missing, beta, alpha);
		assertOrder("email", "asc", beta, missing, alpha);
		assertOrder("email", "desc", alpha, missing, beta);
		assertOrder("team", "asc", beta, alpha, missing);
		assertOrder("team", "desc", alpha, beta, missing);
		assertOrder("jobRole", "asc", beta, alpha, missing);
		assertOrder("jobRole", "desc", alpha, beta, missing);
		assertOrder("supplierName", "asc", beta, alpha, missing);
		assertOrder("supplierName", "desc", alpha, beta, missing);
		assertThat(repository.findPage(listQuery(0, 25, "fullName", "asc", null, null, null)).users())
				.hasSize(3)
				.filteredOn(user -> user.getId().equals(alpha.getId()))
				.singleElement()
				.satisfies(user -> assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN));
	}

	@Test
	void searchesEveryDisplayedFieldCaseInsensitivelyAndTreatsLikeCharactersLiterally() {
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Director"));
		User target = repository.saveAndFlush(User.create(
				"A%_! Person",
				EmailAddress.of("special@example.com"),
				null,
				team.getId(),
				role,
				"External Partners",
				Set.of(UserRole.USER)));
		repository.saveAndFlush(user("Ordinary", "ordinary@example.com"));

		assertSearch("fullName", "%_!", target);
		assertSearch("email", "SPECIAL@", target);
		assertSearch("team", "PLAT", target);
		assertSearch("jobRole", "direc", target);
		assertSearch("supplierName", "PARTNERS", target);
	}

	@Test
	void appliesHealthFiltersAndUsesIdentifierAsTheFinalTieBreaker() {
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		User firstTie = repository.save(User.create("Same Name", EmailAddress.of("first@example.com"), null,
				team.getId(), role, Set.of(UserRole.USER)));
		User secondTie = repository.save(User.create("Same Name", EmailAddress.of("second@example.com"), null,
				team.getId(), role, Set.of(UserRole.USER)));
		User incomplete = repository.save(User.provision("Incomplete", EmailAddress.of("incomplete@example.com"),
				Set.of(UserRole.USER)));
		repository.flush();

		assertThat(repository.findPage(listQuery(0, 25, "fullName", "asc", null, null, "without-team")).users())
				.extracting(User::getId)
				.containsExactly(incomplete.getId());
		assertThat(repository.findPage(
				listQuery(0, 25, "fullName", "asc", null, null, "incomplete-profile")).users())
				.extracting(User::getId)
				.containsExactly(incomplete.getId());
		assertThat(repository.findPage(
				listQuery(0, 25, "fullName", "asc", "fullName", "Same Name", null)).users())
				.extracting(User::getId)
				.containsExactlyElementsOf(List.of(firstTie.getId(), secondTie.getId()).stream().sorted().toList());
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
	void effectiveDetailsCompareEveryReplaceableFieldWithoutMutation() {
		User manager = repository.saveAndFlush(user("manager@example.com"));
		User otherManager = repository.saveAndFlush(user("other-manager@example.com"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		Team otherTeam = teamRepository.saveAndFlush(Team.create("Product", "#654321"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		JobRole otherRole = jobRoleRepository.saveAndFlush(JobRole.create("Architect"));
		User user = User.create("Ada Lovelace", EmailAddress.of("ada@example.com"), manager.getId(), team.getId(),
				role, "External Partners", Set.of(UserRole.USER, UserRole.ADMIN));

		assertThat(user.hasEffectiveDetails("Ada Lovelace", EmailAddress.of("ada@example.com"), manager.getId(),
				team.getId(), role, "  External Partners  ", Set.of(UserRole.ADMIN, UserRole.USER))).isTrue();
		assertThat(user.hasEffectiveDetails("Changed", user.getEmail(), manager.getId(), team.getId(), role,
				user.getSupplierName(), user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), EmailAddress.of("changed@example.com"), manager.getId(),
				team.getId(), role, user.getSupplierName(), user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), user.getEmail(), otherManager.getId(), team.getId(), role,
				user.getSupplierName(), user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), user.getEmail(), manager.getId(), otherTeam.getId(), role,
				user.getSupplierName(), user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), user.getEmail(), manager.getId(), team.getId(), otherRole,
				user.getSupplierName(), user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), user.getEmail(), manager.getId(), team.getId(), role,
				"Different Supplier", user.getRoles())).isFalse();
		assertThat(user.hasEffectiveDetails(user.getFullName(), user.getEmail(), manager.getId(), team.getId(), role,
				user.getSupplierName(), Set.of(UserRole.USER))).isFalse();

		assertThat(user.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(user.getManagerId()).isEqualTo(manager.getId());
		assertThat(user.getTeamId()).isEqualTo(team.getId());
		assertThat(user.getJobRole()).isSameAs(role);
		assertThat(user.getSupplierName()).isEqualTo("External Partners");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void effectiveDetailsTreatAMissingCurrentJobRoleAsADifference() {
		User provisioned = User.provision("Provisioned", EmailAddress.of("provisioned@example.com"),
				Set.of(UserRole.USER));
		JobRole importedRole = jobRoleRepository.saveAndFlush(JobRole.create("Imported Role"));

		assertThat(provisioned.hasEffectiveDetails(
				provisioned.getFullName(),
				provisioned.getEmail(),
				null,
				null,
				importedRole,
				null,
				provisioned.getRoles())).isFalse();
		assertThat(provisioned.getJobRole()).isNull();
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateEmail() {
		repository.saveAndFlush(user("duplicate@example.com"));

		assertThatThrownBy(() -> repository.saveAndFlush(user(" DUPLICATE@EXAMPLE.COM ")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsUnknownManagerReference() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Missing Manager Role"));
		User user = User.create(
				"Missing Manager",
				EmailAddress.of("missing-manager@example.com"),
				UUID.randomUUID(),
				null,
				role,
				Set.of(UserRole.USER));

		assertThatThrownBy(() -> repository.saveAndFlush(user))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_manager")).isTrue());
	}

	@Test
	void databaseRejectsUnknownTeamReference() {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Missing Team Role"));
		User user = User.create(
				"Missing Team",
				EmailAddress.of("missing-team@example.com"),
				null,
				UUID.randomUUID(),
				role,
				Set.of(UserRole.USER));

		assertThatThrownBy(() -> repository.saveAndFlush(user))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(exception -> assertThat(causeContains(exception, "fk_app_user_team")).isTrue());
	}

	@Test
	void reportsManagerAndTeamUsage() {
		User manager = repository.saveAndFlush(user("manager@example.com"));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Report Role"));
		repository.saveAndFlush(User.create(
				"Report",
				EmailAddress.of("report@example.com"),
				manager.getId(),
				team.getId(),
				role,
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
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Team Member Role"));
		repository.saveAndFlush(User.create(
				"Team Member",
				EmailAddress.of("member@example.com"),
				null,
				team.getId(),
				role,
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

	private User user(String email) {
		return user("Example User", email);
	}

	private User user(String fullName, String email) {
		return user(fullName, email, null);
	}

	private User user(String fullName, String email, UUID managerId) {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Role " + UUID.randomUUID()));
		return User.create(fullName, EmailAddress.of(email), managerId, null, role, Set.of(UserRole.USER));
	}

	private void assertOrder(String sort, String direction, User... expected) {
		assertThat(repository.findPage(listQuery(0, 25, sort, direction, null, null, null)).users())
				.extracting(User::getId)
				.containsExactly(java.util.Arrays.stream(expected).map(User::getId).toArray(UUID[]::new));
	}

	private void assertSearch(String field, String query, User expected) {
		assertThat(repository.findPage(listQuery(0, 25, "fullName", "asc", field, query, null)).users())
				.extracting(User::getId)
				.containsExactly(expected.getId());
	}

	private static UserListQuery listQuery(
			int page,
			int size,
			String sort,
			String direction,
			String searchField,
			String query,
			String healthFilter) {
		return UserListQuery.of(page, size, sort, direction, searchField, query, healthFilter);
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

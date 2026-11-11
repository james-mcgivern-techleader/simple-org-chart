package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamService;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {
	private static final JobRole TEST_ROLE = JobRole.create("Test Role");

	@Mock
	private UserRepository repository;

	@Mock
	private JobRoleService jobRoleService;

	@Mock
	private TeamService teamService;

	@Mock
	private ReportingLineValidator reportingLineValidator;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	@InjectMocks
	private UserService service;

	@BeforeEach
	void setUpRole() {
		lenient().when(jobRoleService.get(TEST_ROLE.getId())).thenReturn(TEST_ROLE);
		lenient().when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
	}

	@Test
	void createsUserWithNormalizedEmailAndUuidV7() {
		UserCommand command = new UserCommand("Example User", " Ada@Example.COM ", null, null, TEST_ROLE.getId(),
				"  External Partners Ltd  ", Set.of(UserRole.USER));
		when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = service.create(command);

		assertThat(created.getId().version()).isEqualTo(7);
		assertThat(created.getFullName()).isEqualTo(command.fullName());
		assertThat(created.getEmail().value()).isEqualTo("ada@example.com");
		assertThat(created.getJobRole()).isSameAs(TEST_ROLE);
		assertThat(created.getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(created.getRoles()).containsExactly(UserRole.USER);
		assertThat(created.getSupplierName()).isEqualTo("External Partners Ltd");
		verify(repository).save(created);
		verifyNoInteractions(reportingLineValidator);
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock();
		writeOrder.verify(organisationWrite).markChanged();
		writeOrder.verify(repository).existsByEmail(EmailAddress.of(command.email()));
	}

	@Test
	void resolvesManagerAndTeamWhenCreatingUser() {
		User manager = user("manager@example.com");
		Team team = Team.create("Platform", "#123456");
		UserCommand command = new UserCommand(
				"Example User",
				"person@example.com",
				manager.getId(),
				team.getId(),
				TEST_ROLE.getId(),
				Set.of(UserRole.USER));
		when(repository.findById(manager.getId())).thenReturn(Optional.of(manager));
		when(teamService.get(team.getId())).thenReturn(team);
		when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = service.create(command);

		assertThat(created.getManagerId()).isEqualTo(manager.getId());
		assertThat(created.getTeamId()).isEqualTo(team.getId());
		verifyNoInteractions(reportingLineValidator);
	}

	@Test
	void rejectsUnknownManagerWithoutCreatingUser() {
		UUID managerId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"Example User", "person@example.com", managerId, null, TEST_ROLE.getId(), Set.of(UserRole.USER));
		when(repository.findById(managerId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.create(command)).isInstanceOf(UserNotFoundException.class);

		verify(repository, never()).save(any());
		verifyNoInteractions(reportingLineValidator);
	}

	@Test
	void rejectsUnknownTeamWithoutCreatingUser() {
		UUID teamId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"Example User", "person@example.com", null, teamId, TEST_ROLE.getId(), Set.of(UserRole.USER));
		when(teamService.get(teamId)).thenThrow(new TeamNotFoundException(teamId));

		assertThatThrownBy(() -> service.create(command)).isInstanceOf(TeamNotFoundException.class);

		verify(repository, never()).save(any());
	}

	@Test
	void rejectsDuplicateEmailOnCreate() {
		UserCommand command = command("duplicate@example.com");
		when(repository.existsByEmail(EmailAddress.of(command.email()))).thenReturn(true);

		assertThatThrownBy(() -> service.create(command)).isInstanceOf(DuplicateEmailException.class);

		verify(repository, never()).save(any());
	}

	@Test
	void getsExistingUser() {
		UUID id = UUID.randomUUID();
		User user = user("found@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));

		assertThat(service.get(id)).isSameAs(user);
	}

	@Test
	void getRejectsMissingUser() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.get(id))
				.isInstanceOf(UserNotFoundException.class)
				.hasMessageContaining(id.toString());
	}

	@Test
	void listsUsersInRepositoryOrder() {
		List<User> users = List.of(user("first@example.com"), user("second@example.com"));
		when(repository.findAllByOrderByIdAsc()).thenReturn(users);

		assertThat(service.list()).containsExactlyElementsOf(users);
	}

	@Test
	void listsAPageUsingTheValidatedQuery() {
		UserListQuery query = UserListQuery.of(1, 25, "email", "desc", "team", "Platform", "without-team");
		UserListPage page = new UserListPage(List.of(user("person@example.com")), 1, 25, 26, 2);
		when(repository.findPage(query)).thenReturn(page);

		assertThat(service.list(query)).isSameAs(page);
		verify(repository).findPage(query);
	}

	@Test
	void findsRootsInRepositoryOrder() {
		List<User> roots = List.of(user("first@example.com"), user("second@example.com"));
		when(repository.findAllByManagerIdIsNullOrderByIdAsc()).thenReturn(roots);

		assertThat(service.findUsersWithoutManager()).containsExactlyElementsOf(roots);
	}

	@Test
	void validatesManagerBeforeFindingDirectReports() {
		User manager = user("manager@example.com");
		List<User> reports = List.of(user("first@example.com", manager.getId()));
		when(repository.findById(manager.getId())).thenReturn(Optional.of(manager));
		when(repository.findAllByManagerIdOrderByIdAsc(manager.getId())).thenReturn(reports);

		assertThat(service.findUsersByManagerId(manager.getId())).containsExactlyElementsOf(reports);
	}

	@Test
	void rejectsUnknownManagerBeforeQueryingDirectReports() {
		UUID managerId = UUID.randomUUID();
		when(repository.findById(managerId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.findUsersByManagerId(managerId))
				.isInstanceOf(UserNotFoundException.class);

		verify(repository, never()).findAllByManagerIdOrderByIdAsc(managerId);
	}

	@Test
	void exposesGroupedDirectReportCountsAndSkipsEmptyQueries() {
		UUID managerId = UUID.randomUUID();
		UserRepository.ReportCount reportCount = new UserRepository.ReportCount() {
			@Override
			public UUID getManagerId() {
				return managerId;
			}

			@Override
			public long getReportCount() {
				return 3L;
			}
		};
		when(repository.countReportsByManagerIds(Set.of(managerId))).thenReturn(List.of(
				reportCount));

		assertThat(service.countReportsByManagerIds(Set.of(managerId)))
				.containsExactlyEntriesOf(Map.of(managerId, 3L));
		assertThat(service.countReportsByManagerIds(Set.of())).isEmpty();

		verify(repository, never()).countReportsByManagerIds(Set.of());
	}

	@Test
	void searchesWithValidatedEscapedQuery() {
		UserSearchQuery query = UserSearchQuery.of("A%_! ");
		List<User> users = List.of(user("first@example.com"), user("second@example.com"));
		when(repository.searchByFullName("A!%!_!! ")).thenReturn(users);

		assertThat(service.search(query)).containsExactlyElementsOf(users);
	}

	@Test
	void replacesDetailsAndPreservesIdentifier() {
		User user = user("before@example.com");
		UUID id = user.getId();
		User manager = user("manager@example.com");
		Team team = Team.create("Platform", "#123456");
		JobRole jobRole = JobRole.create("Manager");
		UserCommand command = new UserCommand(
				"After Name",
				" BEFORE@EXAMPLE.COM ",
				manager.getId(),
				team.getId(),
				jobRole.getId(),
				"  External Partners Ltd  ",
				Set.of(UserRole.USER, UserRole.ADMIN));
		when(repository.findById(id)).thenReturn(Optional.of(user));
		when(teamService.get(team.getId())).thenReturn(team);
		when(jobRoleService.get(jobRole.getId())).thenReturn(jobRole);

		User replaced = service.replace(actorId(), id, command);

		assertThat(replaced.getId()).isEqualTo(id);
		assertThat(replaced.getFullName()).isEqualTo("After Name");
		assertThat(replaced.getEmail().value()).isEqualTo("before@example.com");
		assertThat(replaced.getManagerId()).isEqualTo(manager.getId());
		assertThat(replaced.getTeamId()).isEqualTo(team.getId());
		assertThat(replaced.getJobRole()).isSameAs(jobRole);
		assertThat(replaced.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(replaced.getSupplierName()).isEqualTo("External Partners Ltd");
		verify(reportingLineValidator).validate(id, manager.getId());
		verify(repository).existsByEmailAndIdNot(EmailAddress.of(command.email()), id);
		InOrder lockOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		lockOrder.verify(organisationWriteGuard).lock();
		lockOrder.verify(organisationWrite).markChanged();
		lockOrder.verify(repository).findById(id);
		InOrder validationOrder = inOrder(reportingLineValidator, repository, teamService, jobRoleService);
		validationOrder.verify(reportingLineValidator).validate(id, manager.getId());
		validationOrder.verify(repository).existsByEmailAndIdNot(EmailAddress.of(command.email()), id);
		validationOrder.verify(teamService).get(team.getId());
		validationOrder.verify(jobRoleService).get(jobRole.getId());
	}

	@Test
	void replaceRejectsSelfDemotionEvenWhenAnotherAdministratorExists() {
		JobRole originalJobRole = JobRole.create("Original Role");
		UUID originalManagerId = UUID.randomUUID();
		UUID originalTeamId = UUID.randomUUID();
		User user = User.create(
				"Original Name",
				EmailAddress.of("original@example.com"),
				originalManagerId,
				originalTeamId,
				originalJobRole,
				"Original Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN));
		UserCommand command = new UserCommand(
				"Changed Name",
				"changed@example.com",
				UUID.randomUUID(),
				UUID.randomUUID(),
				UUID.randomUUID(),
				"Changed Supplier",
				Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.replace(user.getId(), user.getId(), command))
				.isInstanceOf(SelfAdminChangeNotAllowedException.class);

		assertThat(user.getFullName()).isEqualTo("Original Name");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("original@example.com"));
		assertThat(user.getManagerId()).isEqualTo(originalManagerId);
		assertThat(user.getTeamId()).isEqualTo(originalTeamId);
		assertThat(user.getJobRole()).isSameAs(originalJobRole);
		assertThat(user.getSupplierName()).isEqualTo("Original Supplier");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(repository, never()).existsAdministratorOtherThan(any());
	}

	@Test
	void replaceRejectsRemovingTheFinalAdministrator() {
		User user = administrator("admin@example.com");
		UserCommand command = command("admin@example.com", TEST_ROLE.getId(), Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(false);

		assertThatThrownBy(() -> service.replace(actorId(), user.getId(), command))
				.isInstanceOf(AdministratorRequiredException.class);

		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void replaceAllowsDemotingAnotherAdministratorWhenOneRemains() {
		User user = administrator("admin@example.com");
		UserCommand command = command("admin@example.com", TEST_ROLE.getId(), Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(true);

		service.replace(actorId(), user.getId(), command);

		assertThat(user.getRoles()).containsExactly(UserRole.USER);
	}

	@Test
	void replaceAllowsSelfProfileEditWhenAdminIsRetained() {
		User user = administrator("admin@example.com");
		UserCommand command = new UserCommand(
				"Updated Administrator",
				"admin@example.com",
				null,
				null,
				TEST_ROLE.getId(),
				Set.of(UserRole.USER, UserRole.ADMIN));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));

		service.replace(user.getId(), user.getId(), command);

		assertThat(user.getFullName()).isEqualTo("Updated Administrator");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(repository, never()).existsAdministratorOtherThan(any());
	}

	@Test
	void resolvesJobRoleWhenCreatingUser() {
		JobRole jobRole = JobRole.create("Engineer");
		UserCommand command = command("engineer@example.com", jobRole.getId(), Set.of(UserRole.USER));
		when(jobRoleService.get(jobRole.getId())).thenReturn(jobRole);
		when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = service.create(command);

		assertThat(created.getJobRole()).isSameAs(jobRole);
	}

	@Test
	void rejectsUnknownJobRoleWithoutSavingUser() {
		UUID jobRoleId = UUID.randomUUID();
		UserCommand command = command("unknown-role@example.com", jobRoleId, Set.of(UserRole.USER));
		when(jobRoleService.get(jobRoleId)).thenThrow(new JobRoleNotFoundException(jobRoleId));

		assertThatThrownBy(() -> service.create(command)).isInstanceOf(JobRoleNotFoundException.class);

		verify(repository, never()).save(any());
	}

	@Test
	void rejectsEmailOwnedByAnotherUserOnReplace() {
		User user = user("before@example.com");
		UUID id = user.getId();
		UserCommand command = command("owned@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));
		when(repository.existsByEmailAndIdNot(EmailAddress.of(command.email()), id)).thenReturn(true);

		assertThatThrownBy(() -> service.replace(actorId(), id, command)).isInstanceOf(DuplicateEmailException.class);

		assertThat(user.getEmail().value()).isEqualTo("before@example.com");
	}

	@Test
	void replaceRejectsMissingUser() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.replace(actorId(), id, command("replacement@example.com")))
				.isInstanceOf(UserNotFoundException.class);
	}

	@Test
	void replaceRejectsUserAsTheirOwnManager() {
		User user = user("self-manager@example.com");
		UUID id = user.getId();
		UserCommand command = new UserCommand(
				"Self Manager",
				"self-manager@example.com",
				id,
				null,
				TEST_ROLE.getId(),
				Set.of(UserRole.USER));
		when(repository.findById(id)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.replace(actorId(), id, command))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A user cannot be their own manager");

		assertThat(user.getManagerId()).isNull();
		verifyNoInteractions(reportingLineValidator);
	}

	@Test
	void replaceValidatesUnchangedManagerAndTeam() {
		User manager = user("manager@example.com");
		Team team = Team.create("Platform", "#123456");
		User user = User.create(
				"Example User",
				EmailAddress.of("person@example.com"),
				manager.getId(),
				team.getId(),
				TEST_ROLE,
				Set.of(UserRole.USER));
		UserCommand command = new UserCommand(
				"Updated User",
				"person@example.com",
				manager.getId(),
				team.getId(),
				TEST_ROLE.getId(),
				Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(teamService.get(team.getId())).thenReturn(team);

		service.replace(actorId(), user.getId(), command);

		verify(reportingLineValidator).validate(user.getId(), manager.getId());
		verify(teamService).get(team.getId());
	}

	@Test
	void replaceValidatesNullManager() {
		User user = user("before@example.com");
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));

		service.replace(actorId(), user.getId(), command("before@example.com"));

		verify(reportingLineValidator).validate(user.getId(), null);
	}

	@Test
	void reportingCycleLeavesEveryUserFieldUnchanged() {
		JobRole originalRole = JobRole.create("Original Role");
		UUID originalManagerId = UUID.randomUUID();
		UUID originalTeamId = UUID.randomUUID();
		User user = User.create(
				"Original Name",
				EmailAddress.of("original@example.com"),
				originalManagerId,
				originalTeamId,
				originalRole,
				"Original Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN));
		UUID proposedManagerId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"Changed Name",
				"changed@example.com",
				proposedManagerId,
				UUID.randomUUID(),
				UUID.randomUUID(),
				"Changed Supplier",
				Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(true);
		doThrow(new ReportingCycleException()).when(reportingLineValidator)
				.validate(user.getId(), proposedManagerId);

		assertThatThrownBy(() -> service.replace(actorId(), user.getId(), command))
				.isInstanceOf(ReportingCycleException.class);

		assertThat(user.getFullName()).isEqualTo("Original Name");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("original@example.com"));
		assertThat(user.getManagerId()).isEqualTo(originalManagerId);
		assertThat(user.getTeamId()).isEqualTo(originalTeamId);
		assertThat(user.getJobRole()).isSameAs(originalRole);
		assertThat(user.getSupplierName()).isEqualTo("Original Supplier");
		assertThat(user.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(repository, never()).existsByEmailAndIdNot(any(), any());
		verifyNoInteractions(teamService, jobRoleService);
	}

	@Test
	void replaceRejectsUnknownManagerWithoutChangingUser() {
		User user = user("before@example.com");
		UUID missingManagerId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"Changed Name",
				"changed@example.com",
				missingManagerId,
				null,
				TEST_ROLE.getId(),
				Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		doThrow(new UserNotFoundException(missingManagerId)).when(reportingLineValidator)
				.validate(user.getId(), missingManagerId);

		assertThatThrownBy(() -> service.replace(actorId(), user.getId(), command))
				.isInstanceOf(UserNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Example User");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("before@example.com"));
	}

	@Test
	void replaceRejectsUnknownTeamWithoutChangingUser() {
		User user = user("before@example.com");
		UUID missingTeamId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"Changed Name",
				"changed@example.com",
				null,
				missingTeamId,
				TEST_ROLE.getId(),
				Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(teamService.get(missingTeamId)).thenThrow(new TeamNotFoundException(missingTeamId));

		assertThatThrownBy(() -> service.replace(actorId(), user.getId(), command))
				.isInstanceOf(TeamNotFoundException.class);

		assertThat(user.getFullName()).isEqualTo("Example User");
		assertThat(user.getEmail()).isEqualTo(EmailAddress.of("before@example.com"));
	}

	@Test
	void deletesExistingUser() {
		UUID id = UUID.randomUUID();
		User user = user("delete@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));

		service.delete(actorId(), id);

		verify(repository).delete(user);
		verify(repository).flush();
		InOrder lockOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		lockOrder.verify(organisationWriteGuard).lock();
		lockOrder.verify(organisationWrite).markChanged();
		lockOrder.verify(repository).findById(id);
	}

	@Test
	void deleteRejectsSelfDeletionEvenWhenAnotherAdministratorExists() {
		User user = administrator("admin@example.com");
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.delete(user.getId(), user.getId()))
				.isInstanceOf(SelfAdminChangeNotAllowedException.class);

		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deleteRejectsTheFinalAdministrator() {
		User user = administrator("admin@example.com");
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(false);

		assertThatThrownBy(() -> service.delete(actorId(), user.getId()))
				.isInstanceOf(AdministratorRequiredException.class);

		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deleteChecksAdministratorPolicyBeforeManagerInUse() {
		User user = administrator("admin@example.com");
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(false);
		lenient().when(repository.existsByManagerId(user.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.delete(actorId(), user.getId()))
				.isInstanceOf(AdministratorRequiredException.class);

		verify(repository, never()).existsByManagerId(user.getId());
		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deleteAllowsAnotherAdministratorWhenOneRemains() {
		User user = administrator("admin@example.com");
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(repository.existsAdministratorOtherThan(user.getId())).thenReturn(true);

		service.delete(actorId(), user.getId());

		verify(repository).delete(user);
		verify(repository).flush();
	}

	@Test
	void mutationsFailBeforeQueriesWhenSetupStateIsMissing() {
		UUID id = UUID.randomUUID();
		doThrow(new IllegalStateException("Application setup state is missing"))
				.when(organisationWriteGuard).lock();

		assertThatThrownBy(() -> service.create(command("created@example.com")))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Application setup state is missing");
		assertThatThrownBy(() -> service.replace(actorId(), id, command("replacement@example.com")))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Application setup state is missing");
		assertThatThrownBy(() -> service.delete(actorId(), id))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Application setup state is missing");

		verify(repository, never()).existsByEmail(any());
		verify(repository, never()).findById(any());
		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deleteRejectsManagerWithDirectReports() {
		UUID id = UUID.randomUUID();
		User user = user("manager@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));
		when(repository.existsByManagerId(id)).thenReturn(true);

		assertThatThrownBy(() -> service.delete(actorId(), id)).isInstanceOf(UserInUseException.class);

		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deleteTranslatesManagerConstraintRace() {
		UUID id = UUID.randomUUID();
		User user = user("manager@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));
		org.mockito.Mockito.doThrow(new DataIntegrityViolationException(
				"write failed", new RuntimeException("constraint fk_app_user_manager")))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(actorId(), id)).isInstanceOf(UserInUseException.class);
	}

	@Test
	void deleteRejectsMissingUser() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.delete(actorId(), id)).isInstanceOf(UserNotFoundException.class);
		verify(repository, never()).delete(any());
	}

	@Test
	void rejectsRolesWithoutUser() {
		assertThatThrownBy(() -> User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				TEST_ROLE,
				Set.of(UserRole.ADMIN)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void commandRejectsMissingJobRole() {
		assertThatThrownBy(() -> new UserCommand(
				"Example User", "example@example.com", null, null, null, Set.of(UserRole.USER)))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Job role is required");
	}

	@Test
	void copiesRoleInputDefensively() {
		LinkedHashSet<UserRole> suppliedRoles = new LinkedHashSet<>(Set.of(UserRole.USER));
		User user = User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				TEST_ROLE,
				suppliedRoles);

		suppliedRoles.clear();

		assertThat(user.getRoles()).containsExactly(UserRole.USER);
		assertThatThrownBy(() -> user.getRoles().add(UserRole.ADMIN))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void normalizesSupplierNameAndDerivesContractorStatus() {
		User contractor = User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				TEST_ROLE,
				"  External Partners Ltd  ",
				Set.of(UserRole.USER));

		assertThat(contractor.getSupplierName()).isEqualTo("External Partners Ltd");
		assertThat(contractor.isContractor()).isTrue();

		contractor.replaceProfile("Example User", null, null, TEST_ROLE, "   ");

		assertThat(contractor.getSupplierName()).isNull();
		assertThat(contractor.isContractor()).isFalse();
	}

	@Test
	void rejectsSupplierNameLongerThanTwoHundredCharacters() {
		assertThatThrownBy(() -> User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				TEST_ROLE,
				"x".repeat(201),
				Set.of(UserRole.USER)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Supplier name must be at most 200 characters");
	}

	@Test
	void declaresReadOnlyQueriesAndTransactionalWrites() throws Exception {
		Transactional classTransaction = AnnotatedElementUtils.findMergedAnnotation(
				UserService.class,
				Transactional.class);
		assertThat(classTransaction).isNotNull();
		assertThat(classTransaction.readOnly()).isTrue();

		assertWriteTransaction("create", UserCommand.class);
		assertWriteTransaction("replace", UUID.class, UUID.class, UserCommand.class);
		assertWriteTransaction("delete", UUID.class, UUID.class);
	}

	private static void assertWriteTransaction(String methodName, Class<?>... parameterTypes) throws Exception {
		Method method = UserService.class.getMethod(methodName, parameterTypes);
		Transactional transaction = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);

		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isFalse();
	}

	private static UserCommand command(String email) {
		return command(email, TEST_ROLE.getId(), Set.of(UserRole.USER));
	}

	private static UserCommand command(String email, UUID jobRoleId, Set<UserRole> roles) {
		return new UserCommand("Example User", email, null, null, jobRoleId, roles);
	}

	private static User user(String email) {
		return user(email, null);
	}

	private static User user(String email, UUID managerId) {
		return User.create(
				"Example User",
				EmailAddress.of(email),
				managerId,
				null,
				TEST_ROLE,
				Set.of(UserRole.USER));
	}

	private static User administrator(String email) {
		return User.create(
				"Administrator",
				EmailAddress.of(email),
				null,
				null,
				TEST_ROLE,
				Set.of(UserRole.USER, UserRole.ADMIN));
	}

	private static UUID actorId() {
		return UUID.randomUUID();
	}
}

package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.jobrole.JobRoleService;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

	@Mock
	private UserRepository repository;

	@Mock
	private JobRoleService jobRoleService;

	private UserService service;

	@BeforeEach
	void setUp() {
		service = new UserService(repository, jobRoleService);
	}

	@Test
	void createsUserWithNormalizedEmailAndUuidV7() {
		UserCommand command = new UserCommand("Example User", " Ada@Example.COM ", null, null, null,
				"  External Partners Ltd  ", Set.of(UserRole.USER));
		when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = service.create(command);

		assertThat(created.getId().version()).isEqualTo(7);
		assertThat(created.getFullName()).isEqualTo(command.fullName());
		assertThat(created.getEmail().value()).isEqualTo("ada@example.com");
		assertThat(created.getJobRole()).isNull();
		assertThat(created.getRoles()).containsExactly(UserRole.USER);
		assertThat(created.getSupplierName()).isEqualTo("External Partners Ltd");
		verify(repository).save(created);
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
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		JobRole jobRole = JobRole.create("Manager");
		UserCommand command = new UserCommand(
				"After Name",
				" BEFORE@EXAMPLE.COM ",
				managerId,
				teamId,
				jobRole.getId(),
				"  External Partners Ltd  ",
				Set.of(UserRole.USER, UserRole.ADMIN));
		when(repository.findById(id)).thenReturn(Optional.of(user));
		when(jobRoleService.get(jobRole.getId())).thenReturn(jobRole);

		User replaced = service.replace(id, command);

		assertThat(replaced.getId()).isEqualTo(id);
		assertThat(replaced.getFullName()).isEqualTo("After Name");
		assertThat(replaced.getEmail().value()).isEqualTo("before@example.com");
		assertThat(replaced.getManagerId()).isEqualTo(managerId);
		assertThat(replaced.getTeamId()).isEqualTo(teamId);
		assertThat(replaced.getJobRole()).isSameAs(jobRole);
		assertThat(replaced.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(replaced.getSupplierName()).isEqualTo("External Partners Ltd");
		verify(repository).existsByEmailAndIdNot(EmailAddress.of(command.email()), id);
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

		assertThatThrownBy(() -> service.replace(id, command)).isInstanceOf(DuplicateEmailException.class);

		assertThat(user.getEmail().value()).isEqualTo("before@example.com");
	}

	@Test
	void replaceRejectsMissingUser() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.replace(id, command("replacement@example.com")))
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
				null,
				Set.of(UserRole.USER));
		when(repository.findById(id)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.replace(id, command))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A user cannot be their own manager");

		assertThat(user.getManagerId()).isNull();
	}

	@Test
	void deletesExistingUser() {
		UUID id = UUID.randomUUID();
		User user = user("delete@example.com");
		when(repository.findById(id)).thenReturn(Optional.of(user));

		service.delete(id);

		verify(repository).delete(user);
	}

	@Test
	void deleteRejectsMissingUser() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.delete(id)).isInstanceOf(UserNotFoundException.class);
		verify(repository, never()).delete(any());
	}

	@Test
	void rejectsRolesWithoutUser() {
		assertThatThrownBy(() -> User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				null,
				Set.of(UserRole.ADMIN)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void copiesRoleInputDefensively() {
		LinkedHashSet<UserRole> suppliedRoles = new LinkedHashSet<>(Set.of(UserRole.USER));
		User user = User.create(
				"Example User",
				EmailAddress.of("example@example.com"),
				null,
				null,
				null,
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
				null,
				"  External Partners Ltd  ",
				Set.of(UserRole.USER));

		assertThat(contractor.getSupplierName()).isEqualTo("External Partners Ltd");
		assertThat(contractor.isContractor()).isTrue();

		contractor.replaceProfile("Example User", null, null, null, "   ");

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
				null,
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
		assertWriteTransaction("replace", UUID.class, UserCommand.class);
		assertWriteTransaction("delete", UUID.class);
	}

	private static void assertWriteTransaction(String methodName, Class<?>... parameterTypes) throws Exception {
		Method method = UserService.class.getMethod(methodName, parameterTypes);
		Transactional transaction = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);

		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isFalse();
	}

	private static UserCommand command(String email) {
		return command(email, null, Set.of(UserRole.USER));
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
				null,
				Set.of(UserRole.USER));
	}
}

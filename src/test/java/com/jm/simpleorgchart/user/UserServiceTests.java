package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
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

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

	@Mock
	private UserRepository repository;

	private UserService service;

	@BeforeEach
	void setUp() {
		service = new UserService(repository);
	}

	@Test
	void createsUserWithNormalizedEmailAndUuidV7() {
		UserCommand command = command(" Ada@Example.COM ", null, Set.of(UserRole.USER));
		when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = service.create(command);

		assertThat(created.getId().version()).isEqualTo(7);
		assertThat(created.getFullName()).isEqualTo(command.fullName());
		assertThat(created.getEmail().value()).isEqualTo("ada@example.com");
		assertThat(created.getJobRole()).isNull();
		assertThat(created.getRoles()).containsExactly(UserRole.USER);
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
	void searchesWithValidatedEscapedQuery() {
		UserSearchQuery query = UserSearchQuery.of("A%_! ");
		List<User> users = List.of(user("first@example.com"), user("second@example.com"));
		when(repository.searchByFullName("A!%!_!! ")).thenReturn(users);

		assertThat(service.search(query)).containsExactlyElementsOf(users);
	}

	@Test
	void buildsUserTreeFromOneOrderedRepositoryQuery() {
		User firstRoot = user("first-root@example.com");
		User firstReport = user("first-report@example.com", firstRoot.getId());
		User nestedReport = user("nested-report@example.com", firstReport.getId());
		User secondRoot = user("second-root@example.com");
		when(repository.findAllByOrderByIdAsc())
				.thenReturn(List.of(firstRoot, firstReport, nestedReport, secondRoot));

		List<UserTree> tree = service.getUserTree();

		assertThat(tree).hasSize(2);
		assertThat(tree.get(0).user()).isSameAs(firstRoot);
		assertThat(tree.get(0).reports()).hasSize(1);
		assertThat(tree.get(0).reports().getFirst().user()).isSameAs(firstReport);
		assertThat(tree.get(0).reports().getFirst().reports()).hasSize(1);
		assertThat(tree.get(0).reports().getFirst().reports().getFirst().user()).isSameAs(nestedReport);
		assertThat(tree.get(1).user()).isSameAs(secondRoot);
		assertThat(tree.get(1).reports()).isEmpty();
		verify(repository, times(1)).findAllByOrderByIdAsc();
	}

	@Test
	void replacesDetailsAndPreservesIdentifier() {
		User user = user("before@example.com");
		UUID id = user.getId();
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		UserCommand command = new UserCommand(
				"After Name",
				" BEFORE@EXAMPLE.COM ",
				managerId,
				teamId,
				"Manager",
				Set.of(UserRole.USER, UserRole.ADMIN));
		when(repository.findById(id)).thenReturn(Optional.of(user));

		User replaced = service.replace(id, command);

		assertThat(replaced.getId()).isEqualTo(id);
		assertThat(replaced.getFullName()).isEqualTo("After Name");
		assertThat(replaced.getEmail().value()).isEqualTo("before@example.com");
		assertThat(replaced.getManagerId()).isEqualTo(managerId);
		assertThat(replaced.getTeamId()).isEqualTo(teamId);
		assertThat(replaced.getJobRole()).isEqualTo("Manager");
		assertThat(replaced.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		verify(repository).existsByEmailAndIdNot(EmailAddress.of(command.email()), id);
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
		return command(email, "Engineer", Set.of(UserRole.USER));
	}

	private static UserCommand command(String email, String jobRole, Set<UserRole> roles) {
		return new UserCommand("Example User", email, null, null, jobRole, roles);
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
				"Engineer",
				Set.of(UserRole.USER));
	}
}

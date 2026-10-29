package com.jm.simpleorgchart.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@ExtendWith(MockitoExtension.class)
class TeamServiceTests {

	@Mock
	private TeamRepository repository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	private TeamService service;

	@BeforeEach
	void setUp() {
		service = new TeamService(repository, userRepository, organisationWriteGuard);
		lenient().when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
	}

	@Test
	void trimsNameBeforeCreating() {
		when(repository.save(any(Team.class))).thenAnswer(invocation -> invocation.getArgument(0));

		Team created = service.create(" Platform ", "#123456");

		assertThat(created.getName()).isEqualTo("Platform");
		verify(repository).existsByNameIgnoreCase("Platform");
		verify(repository).save(created);
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock();
		writeOrder.verify(organisationWrite).markChanged();
		writeOrder.verify(repository).existsByNameIgnoreCase("Platform");
	}

	@Test
	void rejectsWhitespacePaddedDuplicateName() {
		when(repository.existsByNameIgnoreCase("platform")).thenReturn(true);

		assertThatThrownBy(() -> service.create(" platform ", "#123456"))
				.isInstanceOf(DuplicateTeamNameException.class);
		verify(repository, never()).save(any());
	}

	@Test
	void allowsCaseOnlyRenameOfSameTeam() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		when(repository.existsByNameIgnoreCaseAndIdNot("PLATFORM", team.getId())).thenReturn(false);

		Team renamed = service.replace(team.getId(), " PLATFORM ", "#abcdef");

		assertThat(renamed).isSameAs(team);
		assertThat(renamed.getName()).isEqualTo("PLATFORM");
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock();
		writeOrder.verify(organisationWrite).markChanged();
		writeOrder.verify(repository).findById(team.getId());
	}

	@Test
	void deleteRejectsMissingTeam() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.delete(id)).isInstanceOf(TeamNotFoundException.class);
		verify(repository, never()).delete(any());
	}

	@Test
	void deleteRejectsReferencedTeam() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		when(userRepository.existsByTeamId(team.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.delete(team.getId())).isInstanceOf(TeamInUseException.class);
		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deletesUnreferencedTeamAndFlushes() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));

		service.delete(team.getId());

		verify(repository).delete(team);
		verify(repository).flush();
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository, userRepository);
		writeOrder.verify(organisationWriteGuard).lock();
		writeOrder.verify(organisationWrite).markChanged();
		writeOrder.verify(repository).findById(team.getId());
	}

	@Test
	void deleteTranslatesTeamConstraintRace() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		doThrow(new DataIntegrityViolationException(
				"write failed", new RuntimeException("constraint fk_app_user_team")))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(team.getId())).isInstanceOf(TeamInUseException.class);
	}

	@Test
	void declaresReadOnlyQueriesAndTransactionalWrites() throws Exception {
		Transactional classTransaction = AnnotatedElementUtils.findMergedAnnotation(
				TeamService.class, Transactional.class);
		assertThat(classTransaction).isNotNull();
		assertThat(classTransaction.readOnly()).isTrue();
		assertWriteTransaction("create", String.class, String.class);
		assertWriteTransaction("replace", UUID.class, String.class, String.class);
		assertWriteTransaction("delete", UUID.class);
	}

	private static void assertWriteTransaction(String methodName, Class<?>... parameterTypes) throws Exception {
		Method method = TeamService.class.getMethod(methodName, parameterTypes);
		Transactional transaction = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);
		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isFalse();
	}
}

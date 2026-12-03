package com.jm.simpleorgchart.team;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.api.PostgresConstraintTestException;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@ExtendWith(MockitoExtension.class)
class TeamServiceTests {

	@Mock
	private TeamRepository repository;

	@Mock
	private PositionRepository positionRepository;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	private TeamService service;

	@BeforeEach
	void setUp() {
		service = new TeamService(repository, positionRepository, organisationWriteGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class));
		lenient().when(organisationWriteGuard.lock(administrator())).thenReturn(organisationWrite);
	}

	@Test
	void trimsNameBeforeCreating() {
		when(repository.save(any(Team.class))).thenAnswer(invocation -> invocation.getArgument(0));

		Team created = service.create(administrator(), " Platform ", "#123456");

		assertThat(created.getName()).isEqualTo("Platform");
		verify(repository).existsByNameIgnoreCase("Platform");
		verify(repository).save(created);
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).existsByNameIgnoreCase("Platform");
		writeOrder.verify(organisationWrite).record(any());
	}

	@Test
	void rejectsWhitespacePaddedDuplicateName() {
		when(repository.existsByNameIgnoreCase("platform")).thenReturn(true);

		assertThatThrownBy(() -> service.create(administrator(), " platform ", "#123456"))
				.isInstanceOf(DuplicateTeamNameException.class);
		verify(repository, never()).save(any());
	}

	@Test
	void allowsCaseOnlyRenameOfSameTeam() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		when(repository.existsByNameIgnoreCaseAndIdNot("PLATFORM", team.getId())).thenReturn(false);

		Team renamed = service.replace(administrator(), team.getId(), " PLATFORM ", "#abcdef");

		assertThat(renamed).isSameAs(team);
		assertThat(renamed.getName()).isEqualTo("PLATFORM");
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).findById(team.getId());
		writeOrder.verify(organisationWrite).record(any());
	}

	@Test
	void listsTeamsWithTeamSize() {
		Team first = Team.create("First", "#ffffff");
		Team second = Team.create("Second", "#123456");
		TeamRepository.TeamSizeProjection firstProjection = projection(first, 2);
		TeamRepository.TeamSizeProjection secondProjection = projection(second, 0);
		when(repository.findAllWithTeamSize()).thenReturn(List.of(firstProjection, secondProjection));

		assertThat(service.listWithTeamSize()).containsExactly(
				new TeamListItem(first, 2),
				new TeamListItem(second, 0));
		verify(positionRepository, never()).existsByTeamId(any());
	}

	@Test
	void deleteRejectsMissingTeam() {
		UUID id = UUID.randomUUID();
		when(repository.findById(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.delete(administrator(), id)).isInstanceOf(TeamNotFoundException.class);
		verify(repository, never()).delete(any());
	}

	@Test
	void deleteRejectsReferencedTeam() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		when(positionRepository.existsByTeamId(team.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.delete(administrator(), team.getId())).isInstanceOf(TeamInUseException.class);
		verify(repository, never()).delete(any());
		verify(repository, never()).flush();
	}

	@Test
	void deletesUnreferencedTeamAndFlushes() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));

		service.delete(administrator(), team.getId());

		verify(repository).delete(team);
		verify(repository).flush();
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository, positionRepository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).findById(team.getId());
		writeOrder.verify(organisationWrite).record(any());
	}

	@Test
	void deleteTranslatesTeamConstraintRace() {
		Team team = Team.create("Platform", "#123456");
		when(repository.findById(team.getId())).thenReturn(Optional.of(team));
		doThrow(PostgresConstraintTestException.violation("fk_org_position_team"))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(administrator(), team.getId())).isInstanceOf(TeamInUseException.class);
	}

	@Test
	void declaresReadOnlyQueriesAndTransactionalWrites() throws Exception {
		Transactional classTransaction = AnnotatedElementUtils.findMergedAnnotation(
				TeamService.class, Transactional.class);
		assertThat(classTransaction).isNotNull();
		assertThat(classTransaction.readOnly()).isTrue();
		assertWriteTransaction("create", com.jm.simpleorgchart.history.OrganisationChangeContext.class, String.class, String.class);
		assertWriteTransaction("replace", com.jm.simpleorgchart.history.OrganisationChangeContext.class, UUID.class, String.class, String.class);
		assertWriteTransaction("delete", com.jm.simpleorgchart.history.OrganisationChangeContext.class, UUID.class);
	}

	private static void assertWriteTransaction(String methodName, Class<?>... parameterTypes) throws Exception {
		Method method = TeamService.class.getMethod(methodName, parameterTypes);
		Transactional transaction = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);
		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isFalse();
	}

	private static TeamRepository.TeamSizeProjection projection(Team team, long teamSize) {
		return new TeamRepository.TeamSizeProjection() {
			@Override
			public Team getTeam() {
				return team;
			}

			@Override
			public long getTeamSize() {
				return teamSize;
			}
		};
	}
}

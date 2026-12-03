package com.jm.simpleorgchart.position;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.api.PostgresConstraintTestException;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class PositionServiceTests {

	@Mock
	private PositionRepository repository;

	@Mock
	private TeamService teamService;

	@Mock
	private JobRoleService jobRoleService;

	@Mock
	private PositionReportingLineValidator reportingLineValidator;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	@Mock
	private UserRepository userRepository;

	private PositionService service;

	@BeforeEach
	void setUp() {
		service = new PositionService(
				repository,
				teamService,
				jobRoleService,
				reportingLineValidator,
				organisationWriteGuard,
				userRepository, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class));
		lenient().when(organisationWriteGuard.lock(administrator())).thenReturn(organisationWrite);
		lenient().when(repository.save(any(Position.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));
	}

	@Test
	void createsPositionWithUuidV7() {
		JobRole role = JobRole.create("Engineer");
		PositionCommand command = new PositionCommand(null, null, role.getId());
		when(jobRoleService.get(role.getId())).thenReturn(role);

		Position created = service.create(administrator(), command);

		assertThat(created.getId().version()).isEqualTo(7);
		assertThat(created.getManagerPositionId()).isNull();
		assertThat(created.getTeamId()).isNull();
		assertThat(created.getJobRole()).isSameAs(role);
		verify(repository).save(created);
		verify(organisationWrite).record(any());
	}

	@Test
	void preservesImportedPositionId() {
		UUID importedId = UUID.fromString("12345678-1234-4234-9234-123456789abc");
		JobRole role = JobRole.create("Engineer");
		PositionCommand command = new PositionCommand(null, null, role.getId());
		when(jobRoleService.get(role.getId())).thenReturn(role);

		Position created = service.createImported(administrator(), importedId, command);

		assertThat(created.getId()).isEqualTo(importedId);
		verify(repository).save(created);
		verify(organisationWrite).record(any());
	}

	@Test
	void effectiveIdenticalReplaceDoesNotMarkOrganisationChanged() {
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(null, null, role);
		PositionCommand command = new PositionCommand(null, null, role.getId());
		when(repository.findById(position.getId())).thenReturn(Optional.of(position));
		when(jobRoleService.get(role.getId())).thenReturn(role);

		Position replaced = service.replace(administrator(), position.getId(), command);

		assertThat(replaced).isSameAs(position);
		verify(organisationWrite, never()).record(any());
		verify(repository, never()).save(any());
	}

	@Test
	void changedReplaceUpdatesStructureAndMarksOrganisationChanged() {
		JobRole oldRole = JobRole.create("Engineer");
		JobRole newRole = JobRole.create("Principal Engineer");
		UUID managerPositionId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		Position position = Position.create(null, null, oldRole);
		PositionCommand command = new PositionCommand(managerPositionId, teamId, newRole.getId());
		when(repository.findById(managerPositionId)).thenReturn(Optional.of(Position.create(null, null, newRole)));
		when(teamService.get(teamId)).thenReturn(com.jm.simpleorgchart.team.Team.create("Platform", "#123456"));
		when(repository.findById(position.getId())).thenReturn(Optional.of(position));
		when(jobRoleService.get(newRole.getId())).thenReturn(newRole);

		Position replaced = service.replace(administrator(), position.getId(), command);

		assertThat(replaced.getManagerPositionId()).isEqualTo(managerPositionId);
		assertThat(replaced.getTeamId()).isEqualTo(teamId);
		assertThat(replaced.getJobRole()).isSameAs(newRole);
		verify(teamService, org.mockito.Mockito.times(2)).get(teamId);
		verify(reportingLineValidator).validate(position.getId(), managerPositionId);
		verify(organisationWrite, org.mockito.Mockito.times(3)).record(any());
	}

	@Test
	void deleteTranslatesOccupantConstraintRace() {
		Position position = position();
		when(repository.findById(position.getId())).thenReturn(Optional.of(position));
		doThrow(PostgresConstraintTestException.violation("fk_app_user_position"))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(administrator(), position.getId()))
				.isInstanceOf(PositionOccupiedException.class);
	}

	@Test
	void deleteTranslatesManagerConstraintRace() {
		Position position = position();
		when(repository.findById(position.getId())).thenReturn(Optional.of(position));
		doThrow(PostgresConstraintTestException.violation("fk_org_position_manager"))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(administrator(), position.getId()))
				.isInstanceOf(PositionInUseException.class);
	}

	@Test
	void deleteLeavesUnknownConstraintUnhandled() {
		Position position = position();
		when(repository.findById(position.getId())).thenReturn(Optional.of(position));
		var failure = PostgresConstraintTestException.violation("unexpected_constraint");
		doThrow(failure).when(repository).flush();

		assertThatThrownBy(() -> service.delete(administrator(), position.getId())).isSameAs(failure);
	}

	private static Position position() {
		return Position.create(null, null, JobRole.create("Engineer"));
	}
}

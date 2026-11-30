package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionOccupiedException;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

	@Mock UserRepository repository;
	@Mock PositionService positions;
	@Mock OrganisationWriteGuard guard;
	@Mock OrganisationWrite write;
	private UserService service;

	@BeforeEach
	void setUp() {
		service = new UserService(repository, positions, guard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchDocumentRepository.class));
		when(guard.lock()).thenReturn(write);
	}

	@Test
	void createsOnlyInAVacantKnownPosition() {
		Position position = Position.create(null, null, JobRole.create("Engineer"));
		when(positions.get(position.getId())).thenReturn(position);
		when(repository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> call.getArgument(0));

		User created = service.create(new UserCommand(
				"Person", "person@example.com", position.getId(), Set.of(UserRole.USER)));

		assertThat(created.getPositionId()).isEqualTo(position.getId());
		verify(write).markChanged();
	}

	@Test
	void rejectsAnotherOccupantWithoutChangingTheUserOrRevision() {
		UUID currentPosition = UUID.randomUUID();
		Position target = Position.create(null, null, JobRole.create("Engineer"));
		User user = User.create("Person", EmailAddress.of("person@example.com"), currentPosition, Set.of(UserRole.USER));
		User occupant = User.create("Occupant", EmailAddress.of("occupant@example.com"), target.getId(), Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(positions.get(target.getId())).thenReturn(target);
		when(repository.findByPositionId(target.getId())).thenReturn(Optional.of(occupant));

		assertThatThrownBy(() -> service.assignPosition(user.getId(), target.getId()))
				.isInstanceOf(PositionOccupiedException.class);

		assertThat(user.getPositionId()).isEqualTo(currentPosition);
		verify(write, never()).markChanged();
	}

	@Test
	void assigningTheCurrentPositionIsAnEffectiveNoOp() {
		Position position = Position.create(null, null, JobRole.create("Engineer"));
		User user = User.create("Person", EmailAddress.of("person@example.com"), position.getId(), Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));
		when(positions.get(position.getId())).thenReturn(position);

		assertThat(service.assignPosition(user.getId(), position.getId())).isSameAs(user);

		verify(repository, never()).findByPositionId(position.getId());
		verify(write, never()).markChanged();
	}

	@Test
	void deletionDoesNotConsultReportingRelationships() {
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), UUID.randomUUID(), Set.of(UserRole.USER));
		when(repository.findById(user.getId())).thenReturn(Optional.of(user));

		service.delete(UUID.randomUUID(), user.getId());

		verify(repository).delete(user);
		verify(repository).flush();
		verify(write).markChanged();
	}
}

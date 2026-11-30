package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTests {

	@Mock UserRepository users;
	@Mock PositionService positions;
	@Mock OrganisationWriteGuard guard;
	@Mock OrganisationWrite write;
	private UserProfileService service;

	@BeforeEach
	void setUp() {
		service = new UserProfileService(users, positions, guard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), null, null, null);
	}

	@Test
	void firstCompletionCreatesAndAssignsOnePosition() {
		User user = User.provision("Person", EmailAddress.of("person@example.com"), Set.of(UserRole.USER));
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(UUID.randomUUID(), UUID.randomUUID(), role);
		UserProfileCommand command = new UserProfileCommand(
				"Completed", position.getManagerPositionId(), position.getTeamId(), role.getId(), null);
		when(guard.lock()).thenReturn(write);
		when(users.findById(user.getId())).thenReturn(Optional.of(user));
		when(positions.create(new PositionCommand(
				command.managerPositionId(), command.teamId(), command.jobRoleId()))).thenReturn(position);

		UserProfileResponse response = service.update(user.getId(), command);

		assertThat(response.positionId()).isEqualTo(position.getId());
		assertThat(user.getPositionId()).isEqualTo(position.getId());
		assertThat(user.isProfileComplete()).isTrue();
		verify(write).markChanged();
	}

	@Test
	void identicalCompletedProfileIsANoOpAndKeepsPositionIdentity() {
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(null, null, role);
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), position.getId(), "Supplier", Set.of(UserRole.USER));
		user.completeProfile();
		UserProfileCommand command = new UserProfileCommand("Person", null, null, role.getId(), " Supplier ");
		when(guard.lock()).thenReturn(write);
		when(users.findById(user.getId())).thenReturn(Optional.of(user));
		when(positions.replace(position.getId(), new PositionCommand(null, null, role.getId()))).thenReturn(position);

		UserProfileResponse response = service.update(user.getId(), command);

		assertThat(response.positionId()).isEqualTo(position.getId());
		verify(write, never()).markChanged();
	}
}

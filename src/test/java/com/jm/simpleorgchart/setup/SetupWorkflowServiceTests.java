package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.history.OrganisationBaselineService;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRequest;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserProfileService;

@ExtendWith(MockitoExtension.class)
class SetupWorkflowServiceTests {

	@Mock OrganisationWriteGuard organisationWriteGuard;
	@Mock OrganisationWrite organisationWrite;
	@Mock JobRoleService jobRoleService;
	@Mock TeamService teamService;
	@Mock UserProfileService profileService;
	@Mock OrganisationBaselineService baselineService;
	private SetupWorkflowService service;

	@BeforeEach
	void setUp() {
		service = new SetupWorkflowService(organisationWriteGuard, jobRoleService, teamService, profileService, baselineService);
		when(organisationWriteGuard.lock()).thenReturn(organisationWrite);
	}

	@Test
	void createsJobRoleForOwnerAndRecordsItsId() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = claimed(owner);
		JobRole role = JobRole.create("Engineer");
		when(organisationWrite.setup()).thenReturn(setup);
		when(jobRoleService.create("Engineer")).thenReturn(role);

		SetupStatus status = service.createJobRole(owner, new JobRoleRequest("Engineer"));

		assertThat(status.step()).isEqualTo(SetupStep.TEAM);
		assertThat(status.jobRoleId()).isEqualTo(role.getId());
		assertThat(setup.getJobRoleId()).isEqualTo(role.getId());
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void createsOptionalTeamAndAdvancesToProfile() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = atTeam(owner);
		Team team = Team.create("Platform", "#123ABC");
		when(organisationWrite.setup()).thenReturn(setup);
		when(teamService.create("Platform", "#123ABC")).thenReturn(team);

		SetupStatus created = service.createTeam(owner, new TeamRequest("Platform", "#123ABC"));
		assertThat(created.step()).isEqualTo(SetupStep.PROFILE);
		assertThat(created.teamId()).isEqualTo(team.getId());
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void skipsOptionalTeamWithoutMarkingOrganisationChanged() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup skippedSetup = atTeam(owner);
		when(organisationWrite.setup()).thenReturn(skippedSetup);

		SetupStatus skipped = service.skipTeam(owner);

		assertThat(skipped.step()).isEqualTo(SetupStep.PROFILE);
		assertThat(skipped.teamId()).isNull();
		verify(organisationWriteGuard).lock();
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void completesOwnersProfile() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = atTeam(owner);
		setup.skipTeam();
		UserProfileCommand command = new UserProfileCommand("Ada", null, null, setup.getJobRoleId(), null);
		when(organisationWrite.setup()).thenReturn(setup);

		SetupStatus status = service.completeProfile(owner, command);

		assertThat(status.step()).isEqualTo(SetupStep.COMPLETE);
		verify(profileService).update(owner, command);
		verify(baselineService).establish(owner, "Ada");
		verify(organisationWrite, never()).markChanged();
	}

	@Test
	void rejectsNonOwnerAndOutOfOrderRetriesBeforeCallingDomainServices() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = claimed(owner);
		when(organisationWrite.setup()).thenReturn(setup);

		assertThatThrownBy(() -> service.createJobRole(UUID.randomUUID(), new JobRoleRequest("Engineer")))
				.isInstanceOf(SetupOwnerRequiredException.class);
		assertThatThrownBy(() -> service.createTeam(owner, new TeamRequest("Platform", "#123456")))
				.isInstanceOf(SetupStepConflictException.class);
		verifyNoInteractions(jobRoleService, teamService, profileService);
	}

	@Test
	void downstreamFailureDoesNotAdvanceSetup() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = claimed(owner);
		when(organisationWrite.setup()).thenReturn(setup);
		when(jobRoleService.create("Engineer")).thenThrow(new IllegalStateException("failed"));

		assertThatThrownBy(() -> service.createJobRole(owner, new JobRoleRequest("Engineer")))
				.isInstanceOf(IllegalStateException.class);
		assertThat(setup.getStep()).isEqualTo(SetupStep.JOB_ROLE);
		assertThat(setup.getJobRoleId()).isNull();
	}

	@Test
	void completionForcesTheSetupSelectedRootStructure() {
		UUID owner = UUID.randomUUID();
		ApplicationSetup setup = atTeam(owner);
		UUID selectedTeam = UUID.randomUUID();
		setup.recordTeam(selectedTeam);
		UserProfileCommand command = new UserProfileCommand(
				"Ada", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Supplier");
		when(organisationWrite.setup()).thenReturn(setup);

		SetupStatus status = service.completeProfile(owner, command);

		assertThat(status.step()).isEqualTo(SetupStep.COMPLETE);
		verify(profileService).update(owner, new UserProfileCommand(
				"Ada", null, selectedTeam, setup.getJobRoleId(), "Supplier"));
	}

	private static ApplicationSetup claimed(UUID owner) {
		ApplicationSetup setup = ApplicationSetup.unclaimed();
		setup.claim(owner);
		return setup;
	}

	private static ApplicationSetup atTeam(UUID owner) {
		ApplicationSetup setup = claimed(owner);
		setup.recordJobRole(UUID.randomUUID());
		return setup;
	}
}

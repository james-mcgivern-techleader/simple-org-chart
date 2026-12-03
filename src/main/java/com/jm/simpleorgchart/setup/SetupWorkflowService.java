package com.jm.simpleorgchart.setup;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.history.OrganisationBaselineService;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRequest;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserProfileService;

@Service
public class SetupWorkflowService {

	private final OrganisationWriteGuard organisationWriteGuard;
	private final JobRoleService jobRoleService;
	private final TeamService teamService;
	private final UserProfileService profileService;
	private final OrganisationBaselineService baselineService;

	public SetupWorkflowService(
			OrganisationWriteGuard organisationWriteGuard,
			JobRoleService jobRoleService,
			TeamService teamService,
			UserProfileService profileService,
			OrganisationBaselineService baselineService) {
		this.organisationWriteGuard = organisationWriteGuard;
		this.jobRoleService = jobRoleService;
		this.teamService = teamService;
		this.profileService = profileService;
		this.baselineService = baselineService;
	}

	@Transactional
	public SetupStatus createJobRole(UUID userId, JobRoleRequest request) {
		ApplicationSetup setup = ownedAt(userId, SetupStep.JOB_ROLE);
		JobRole role = jobRoleService.createDuringSetup(userId,request.name());
		setup.recordJobRole(role.getId());
		return SetupStatus.owner(setup);
	}

	@Transactional
	public SetupStatus createTeam(UUID userId, TeamRequest request) {
		ApplicationSetup setup = ownedAt(userId, SetupStep.TEAM);
		Team team = teamService.createDuringSetup(userId,request.name(), request.colour());
		setup.recordTeam(team.getId());
		return SetupStatus.owner(setup);
	}

	@Transactional
	public SetupStatus skipTeam(UUID userId) {
		ApplicationSetup setup = ownedAt(userId, SetupStep.TEAM);
		setup.skipTeam();
		return SetupStatus.owner(setup);
	}

	@Transactional
	public SetupStatus completeProfile(UUID userId, UserProfileCommand command) {
		ApplicationSetup setup = organisationWriteGuard.lock().setup();
		if (!userId.equals(setup.getOwnerUserId())) throw new SetupOwnerRequiredException();
		if (setup.getStep() == SetupStep.COMPLETE) {
			baselineService.verifyEstablished();
			return SetupStatus.owner(setup);
		}
		if (setup.getStep() != SetupStep.PROFILE) throw new SetupStepConflictException(SetupStep.PROFILE, setup.getStep());
		profileService.completeDuringSetup(userId, new UserProfileCommand(
				command.fullName(),
				null,
				setup.getTeamId(),
				setup.getJobRoleId(),
				command.supplierName()));
		setup.complete();
		baselineService.establish(userId, command.fullName());
		return SetupStatus.owner(setup);
	}

	private ApplicationSetup ownedAt(UUID userId, SetupStep expected) {
		ApplicationSetup setup = organisationWriteGuard.lock().setup();
		if (!userId.equals(setup.getOwnerUserId())) {
			throw new SetupOwnerRequiredException();
		}
		if (setup.getStep() != expected) {
			throw new SetupStepConflictException(expected, setup.getStep());
		}
		return setup;
	}
}

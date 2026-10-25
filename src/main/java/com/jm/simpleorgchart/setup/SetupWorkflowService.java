package com.jm.simpleorgchart.setup;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRequest;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserProfileService;

@Service
public class SetupWorkflowService {

	private final ApplicationSetupRepository repository;
	private final JobRoleService jobRoleService;
	private final TeamService teamService;
	private final UserProfileService profileService;

	public SetupWorkflowService(
			ApplicationSetupRepository repository,
			JobRoleService jobRoleService,
			TeamService teamService,
			UserProfileService profileService) {
		this.repository = repository;
		this.jobRoleService = jobRoleService;
		this.teamService = teamService;
		this.profileService = profileService;
	}

	@Transactional
	public SetupStatus createJobRole(UUID userId, JobRoleRequest request) {
		ApplicationSetup setup = ownedAt(userId, SetupStep.JOB_ROLE);
		JobRole role = jobRoleService.create(request.name());
		setup.recordJobRole(role.getId());
		return SetupStatus.owner(setup);
	}

	@Transactional
	public SetupStatus createTeam(UUID userId, TeamRequest request) {
		ApplicationSetup setup = ownedAt(userId, SetupStep.TEAM);
		Team team = teamService.create(request.name(), request.colour());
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
		ApplicationSetup setup = ownedAt(userId, SetupStep.PROFILE);
		profileService.update(userId, command);
		setup.complete();
		return SetupStatus.owner(setup);
	}

	private ApplicationSetup ownedAt(UUID userId, SetupStep expected) {
		ApplicationSetup setup = repository.findSingletonForUpdate()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		if (!userId.equals(setup.getOwnerUserId())) {
			throw new SetupOwnerRequiredException();
		}
		if (setup.getStep() != expected) {
			throw new SetupStepConflictException(expected, setup.getStep());
		}
		return setup;
	}
}

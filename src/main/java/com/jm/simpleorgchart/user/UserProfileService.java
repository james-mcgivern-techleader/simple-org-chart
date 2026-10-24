package com.jm.simpleorgchart.user;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.TeamService;

@Service
@Transactional(readOnly = true)
public class UserProfileService {

	private final UserRepository userRepository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;

	public UserProfileService(
			UserRepository userRepository,
			TeamService teamService,
			JobRoleService jobRoleService) {
		this.userRepository = userRepository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
	}

	public User get(UUID userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
	}

	@Transactional
	public User update(UUID userId, UserProfileCommand command) {
		User user = get(userId);
		validateManager(userId, user.getManagerId(), command.managerId());
		validateTeam(user.getTeamId(), command.teamId());
		JobRole jobRole = resolveJobRole(command.jobRoleId());
		user.replaceProfile(command.fullName(), command.managerId(), command.teamId(), jobRole, command.supplierName());
		return user;
	}

	private void validateManager(UUID userId, UUID currentManagerId, UUID managerId) {
		if (userId.equals(managerId)) {
			throw new IllegalArgumentException("A user cannot be their own manager");
		}
		if (Objects.equals(currentManagerId, managerId)) {
			return;
		}
		if (managerId != null && userRepository.findById(managerId).isEmpty()) {
			throw new UserNotFoundException(managerId);
		}
	}

	private void validateTeam(UUID currentTeamId, UUID teamId) {
		if (!Objects.equals(currentTeamId, teamId) && teamId != null) {
			teamService.get(teamId);
		}
	}

	private JobRole resolveJobRole(UUID jobRoleId) {
		return jobRoleId == null ? null : jobRoleService.get(jobRoleId);
	}
}

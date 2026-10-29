package com.jm.simpleorgchart.user;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.team.TeamService;

@Service
@Transactional(readOnly = true)
public class UserProfileService {

	private final UserRepository userRepository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;
	private final ReportingLineValidator reportingLineValidator;
	private final OrganisationWriteGuard organisationWriteGuard;

	public UserProfileService(
			UserRepository userRepository,
			TeamService teamService,
			JobRoleService jobRoleService,
			ReportingLineValidator reportingLineValidator,
			OrganisationWriteGuard organisationWriteGuard) {
		this.userRepository = userRepository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
		this.reportingLineValidator = reportingLineValidator;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	public User get(UUID userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
	}

	@Transactional
	public User update(UUID userId, UserProfileCommand command) {
		organisationWriteGuard.lock().markChanged();
		User user = get(userId);
		if (userId.equals(command.managerId())) {
			throw new IllegalArgumentException("A user cannot be their own manager");
		}
		reportingLineValidator.validate(userId, command.managerId());
		validateTeam(command.teamId());
		JobRole jobRole = jobRoleService.get(command.jobRoleId());
		user.replaceProfile(command.fullName(), command.managerId(), command.teamId(), jobRole, command.supplierName());
		user.completeProfile();
		return user;
	}

	private void validateTeam(UUID teamId) {
		if (teamId != null) {
			teamService.get(teamId);
		}
	}
}

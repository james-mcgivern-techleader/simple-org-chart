package com.jm.simpleorgchart.user;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(readOnly = true)
public class UserProfileService {

	private final DirectorySearchRefreshService searchRefresh;

	private final UserRepository userRepository;
	private final PositionService positionService;
	private final OrganisationWriteGuard organisationWriteGuard;

	public UserProfileService(
			UserRepository userRepository,
			PositionService positionService,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh) {
		this.searchRefresh = searchRefresh;
		this.userRepository = userRepository;
		this.positionService = positionService;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	public UserProfileResponse get(UUID userId) {
		User user = getUser(userId);
		return response(user);
	}

	@Transactional
	public UserProfileResponse update(UUID userId, UserProfileCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock();
		User user = getUser(userId);
		UUID oldPositionId = user.getPositionId();
		Position position;
		if (user.getPositionId() == null) {
			position = positionService.create(new PositionCommand(
					command.managerPositionId(), command.teamId(), command.jobRoleId()));
			user.assignPosition(position.getId());
		}
		else {
			position = positionService.replace(user.getPositionId(), new PositionCommand(
					command.managerPositionId(), command.teamId(), command.jobRoleId()));
		}

		boolean userChanged = !user.hasEffectiveProfile(command.fullName(), command.supplierName())
				|| !user.isProfileComplete();
		if (userChanged) {
			user.replaceProfile(command.fullName(), command.supplierName());
			user.completeProfile();
			write.markChanged();
		}
		if (userChanged || oldPositionId == null) searchRefresh.refreshPersonAndReports(userId, oldPositionId);
		return UserProfileResponse.from(user, position);
	}

	private User getUser(UUID userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
	}

	private UserProfileResponse response(User user) {
		Position position = user.getPositionId() == null ? null : positionService.get(user.getPositionId());
		return UserProfileResponse.from(user, position);
	}
}

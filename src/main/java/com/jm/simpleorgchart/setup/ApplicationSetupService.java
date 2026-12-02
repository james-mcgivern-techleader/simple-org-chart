package com.jm.simpleorgchart.setup;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.history.OrganisationBaselineService;
import com.jm.simpleorgchart.user.UserRole;

@Service
public class ApplicationSetupService {

	private final ApplicationSetupRepository repository;
	private final OrganisationWriteGuard organisationWriteGuard;
	private final OrganisationBaselineService baselineService;

	public ApplicationSetupService(
			ApplicationSetupRepository repository,
			OrganisationWriteGuard organisationWriteGuard,
			OrganisationBaselineService baselineService) {
		this.repository = repository;
		this.organisationWriteGuard = organisationWriteGuard;
		this.baselineService = baselineService;
	}

	@Transactional
	public User claimFirstLogin(User user) {
		OrganisationWrite write = organisationWriteGuard.lock();
		ApplicationSetup setup = write.setup();
		if (setup.getStep() == SetupStep.UNCLAIMED) {
			write.markChanged();
			user.grantRole(UserRole.ADMIN);
			setup.claim(user.getId());
		}
		return user;
	}

	@Transactional(readOnly = true)
	public Optional<SetupStatus> statusFor(UUID userId) {
		ApplicationSetup setup = repository.findSingleton()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		if (setup.getStep() == SetupStep.COMPLETE) {
			baselineService.verifyEstablished();
			return Optional.empty();
		}
		return Optional.of(userId.equals(setup.getOwnerUserId())
				? SetupStatus.owner(setup)
				: SetupStatus.waiting());
	}

	@Transactional(readOnly = true)
	public boolean isComplete() {
		boolean complete = repository.findSingleton()
				.map(setup -> setup.getStep() == SetupStep.COMPLETE)
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		if (complete) baselineService.verifyEstablished();
		return complete;
	}
}

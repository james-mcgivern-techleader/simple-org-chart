package com.jm.simpleorgchart.setup;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

@Service
public class ApplicationSetupService {

	private final ApplicationSetupRepository repository;

	public ApplicationSetupService(ApplicationSetupRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public User claimFirstLogin(User user) {
		ApplicationSetup setup = repository.findSingletonForUpdate()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		if (setup.getStep() == SetupStep.UNCLAIMED) {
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
			return Optional.empty();
		}
		return Optional.of(userId.equals(setup.getOwnerUserId())
				? SetupStatus.owner(setup)
				: SetupStatus.waiting());
	}

	@Transactional(readOnly = true)
	public boolean isComplete() {
		return repository.findSingleton()
				.map(setup -> setup.getStep() == SetupStep.COMPLETE)
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
	}
}

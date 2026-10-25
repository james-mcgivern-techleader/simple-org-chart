package com.jm.simpleorgchart.setup;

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
}

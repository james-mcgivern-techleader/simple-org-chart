package com.jm.simpleorgchart.user;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.setup.ApplicationSetupRepository;

@Component
class AdministratorWriteLock {

	private final ApplicationSetupRepository repository;

	AdministratorWriteLock(ApplicationSetupRepository repository) {
		this.repository = repository;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	void acquire() {
		repository.findSingletonForUpdate()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
	}
}

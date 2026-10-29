package com.jm.simpleorgchart.setup;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class OrganisationWriteGuard {

	private final ApplicationSetupRepository repository;
	private final Object transactionResourceKey = new Object();

	OrganisationWriteGuard(ApplicationSetupRepository repository) {
		this.repository = repository;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public OrganisationWrite lock() {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			throw new IllegalStateException("Transaction synchronization is not active");
		}

		ApplicationSetup setup = repository.findSingletonForUpdate()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		OrganisationWriteState state = (OrganisationWriteState) TransactionSynchronizationManager
				.getResource(transactionResourceKey);
		if (state == null) {
			state = new OrganisationWriteState();
			TransactionSynchronizationManager.bindSynchronizedResource(transactionResourceKey, state);
		}
		return new OrganisationWrite(transactionResourceKey, state, setup);
	}
}

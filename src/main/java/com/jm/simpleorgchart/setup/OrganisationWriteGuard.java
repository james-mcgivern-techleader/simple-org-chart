package com.jm.simpleorgchart.setup;

import java.util.Objects;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jm.simpleorgchart.history.OrganisationChangeContext;
import com.jm.simpleorgchart.history.OrganisationHistoryRecorder;

@Component
public class OrganisationWriteGuard {

	private final ApplicationSetupRepository repository;
	private final OrganisationHistoryRecorder recorder;
	private final EntityManager entityManager;
	private final Object transactionResourceKey = new Object();

	OrganisationWriteGuard(ApplicationSetupRepository repository, OrganisationHistoryRecorder recorder, EntityManager entityManager) {
		this.repository = repository;
		this.recorder = recorder;
		this.entityManager = entityManager;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public OrganisationWrite lock() {
		return acquire(null);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public OrganisationWrite lock(OrganisationChangeContext context) {
		return acquire(Objects.requireNonNull(context, "Change context is required"));
	}

	private OrganisationWrite acquire(OrganisationChangeContext context) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			throw new IllegalStateException("Transaction synchronization is not active");
		}
		if (context != null && TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
			throw new IllegalStateException("History recording requires a writable transaction");
		}

		ApplicationSetup setup = repository.findSingletonForUpdate()
				.orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		OrganisationWriteState state = (OrganisationWriteState) TransactionSynchronizationManager
				.getResource(transactionResourceKey);
		if (state == null) {
			// A pessimistic query obtains the lock but can return a previously cached stale entity.
			entityManager.refresh(setup);
			state = new OrganisationWriteState();
			state.recorder = recorder;
			TransactionSynchronizationManager.bindSynchronizedResource(transactionResourceKey, state);
		}
		if (context != null) {
			if (state.advanced) throw new IllegalStateException("Cannot mix legacy revision changes and semantic history");
			if (state.recording == null) {
				long initialRevision = setup.getOrganisationRevision();
				state.recording = recorder.begin(context, initialRevision, setup.getStep() == SetupStep.COMPLETE, () -> {
					ApplicationSetup current = repository.findSingletonForUpdate().orElseThrow();
					if (current.getOrganisationRevision() != initialRevision) {
						throw new IllegalStateException("Organisation revision changed outside its history recorder");
					}
					current.advanceOrganisationRevision();
					return current.getOrganisationRevision();
				});
			}
			else state.recording.requireCompatible(context);
		}
		return new OrganisationWrite(transactionResourceKey, state, setup);
	}
}

package com.jm.simpleorgchart.setup;

import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class OrganisationWrite {

	private final Object transactionResourceKey;
	private final OrganisationWriteState state;
	private final ApplicationSetup setup;

	OrganisationWrite(Object transactionResourceKey, OrganisationWriteState state, ApplicationSetup setup) {
		this.transactionResourceKey = transactionResourceKey;
		this.state = state;
		this.setup = setup;
	}

	public void markChanged() {
		requireBoundTransaction();
		if (state.advanced || setup.getStep() != SetupStep.COMPLETE) {
			return;
		}
		setup.advanceOrganisationRevision();
		state.advanced = true;
	}

	public long currentRevision() {
		requireBoundTransaction();
		return setup.getOrganisationRevision();
	}

	private void requireBoundTransaction() {
		if (!TransactionSynchronizationManager.isSynchronizationActive()
				|| TransactionSynchronizationManager.getResource(transactionResourceKey) != state) {
			throw new IllegalStateException("Organisation write is no longer bound to the current transaction");
		}
	}

	ApplicationSetup setup() {
		return setup;
	}
}

final class OrganisationWriteState {

	boolean advanced;
}

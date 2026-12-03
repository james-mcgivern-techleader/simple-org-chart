package com.jm.simpleorgchart.setup;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jm.simpleorgchart.history.OrganisationChangeActor;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryRecorder;

public final class OrganisationWrite {

	private final Object transactionResourceKey;
	private final OrganisationWriteState state;
	private final ApplicationSetup setup;

	OrganisationWrite(Object transactionResourceKey, OrganisationWriteState state, ApplicationSetup setup) {
		this.transactionResourceKey = transactionResourceKey;
		this.state = state;
		this.setup = setup;
	}

	/** Temporary migration bridge; removed once all revision-producing services record semantic events. */
	@Deprecated(forRemoval = true)
	public void markChanged() {
		requireBoundTransaction();
		if (state.recording != null) {
			state.recorder.markRollbackOnly();
			throw new IllegalStateException("Cannot mix legacy revision changes and semantic history");
		}
		if (state.advanced || setup.getStep() != SetupStep.COMPLETE) {
			return;
		}
		setup.advanceOrganisationRevision();
		state.advanced = true;
	}

	public long currentRevision() {
		requireBoundTransaction();
		return state.recording == null ? setup.getOrganisationRevision() : state.recording.currentRevision();
	}

	public void record(OrganisationHistoryEvent event) {
		requireBoundTransaction();
		requireRecording().record(event);
	}

	public void bindActor(OrganisationChangeActor actor) {
		requireBoundTransaction();
		requireRecording().bindActor(actor);
	}

	private OrganisationHistoryRecorder.Recording requireRecording() {
		if (state.recording == null) {
			state.recorder.markRollbackOnly();
			throw new IllegalStateException("An explicit change context is required to record history");
		}
		return state.recording;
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
	OrganisationHistoryRecorder recorder;
	OrganisationHistoryRecorder.Recording recording;
}

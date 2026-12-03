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

	/** Setup writes are folded into the baseline and are unavailable once it exists. */
	public void requireSetupOwner(java.util.UUID owner, SetupStep expected) {
		requireBoundTransaction();
		if(!owner.equals(setup.getOwnerUserId()))throw new SetupOwnerRequiredException();
		if(expected==SetupStep.COMPLETE||setup.getStep()!=expected)throw new SetupStepConflictException(expected,setup.getStep());
	}

	public long currentRevision() {
		requireBoundTransaction();
		return state.recording == null ? setup.getOrganisationRevision() : state.recording.currentRevision();
	}

	public void record(OrganisationHistoryEvent event) {
		requireBoundTransaction();
		requireRecording().record(event);
	}

	public void recordControl(com.jm.simpleorgchart.history.ValidatedHistoryControl transition) {
		requireBoundTransaction();requireRecording().recordControl(transition);
	}

	/** Identity only; the control capability cannot be constructed outside the history boundary. */
	public OrganisationHistoryRecorder.Recording recording() { requireBoundTransaction();return requireRecording(); }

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

	OrganisationHistoryRecorder recorder;
	OrganisationHistoryRecorder.Recording recording;
}

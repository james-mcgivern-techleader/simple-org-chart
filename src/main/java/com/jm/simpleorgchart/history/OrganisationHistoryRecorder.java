package com.jm.simpleorgchart.history;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Finalizes the ledger inside the same transaction as the locked live organisation. */
@Component
public class OrganisationHistoryRecorder {

	private final OrganisationHistoryStore store;
	private final ObjectProvider<OrganisationBaselineService> baseline;
	private final EntityManager entityManager;
	private final EntityManagerFactory entityManagerFactory;
	private final Clock clock;
	private final ObjectProvider<OrganisationHistoryCheckpointService> checkpoints;
	private final OrganisationHistoryEventCodec codec = new OrganisationHistoryEventCodec();

	public OrganisationHistoryRecorder(OrganisationHistoryStore store, ObjectProvider<OrganisationBaselineService> baseline,
			EntityManager entityManager, EntityManagerFactory entityManagerFactory, Clock clock, ObjectProvider<OrganisationHistoryCheckpointService> checkpoints) {
		this.store = store; this.baseline = baseline; this.entityManager = entityManager;
		this.entityManagerFactory = entityManagerFactory; this.clock = clock;
		this.checkpoints = checkpoints;
	}

	/** The caller already owns the setup-row lock. The callback reattaches setup if a service clears JPA. */
	public Recording begin(OrganisationChangeContext context, long initialRevision, boolean completed, LongSupplier advanceRevision) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()
				|| !TransactionSynchronizationManager.isSynchronizationActive()
				|| TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
			throw new IllegalStateException("History recording requires a writable transaction");
		}
		StoredHistoryCursor cursor = null;
		if (completed) {
			baseline.getObject().verifyEstablished();
			cursor = store.loadCursor().orElseThrow(() -> new IllegalStateException("Organisation history cursor is missing"));
			if (cursor.revision() != initialRevision) throw new IllegalStateException("Organisation revision and history cursor disagree");
		}
		var recording = new Recording(context, initialRevision, cursor, advanceRevision);
		TransactionSynchronizationManager.registerSynchronization(recording);
		return recording;
	}

	/** Also poison caught record/bind failures: a caller must never commit a dirty row without its event. */
	public void markRollbackOnly() {
		if (TransactionSynchronizationManager.getResource(entityManagerFactory) instanceof EntityManagerHolder holder) {
			holder.setRollbackOnly();
			// JpaTransactionManager checks EntityTransaction, not the resource-holder flag, at commit.
			var transaction = holder.getEntityManager().getTransaction();
			if (transaction.isActive()) transaction.setRollbackOnly();
		}
	}

	public final class Recording implements TransactionSynchronization {
		private OrganisationChangeContext context;
		private final long initialRevision;
		private final StoredHistoryCursor cursor;
		private final LongSupplier advanceRevision;
		private final List<OrganisationHistoryEvent> events = new ArrayList<>();
		private boolean finalizing;
		private boolean failed;
		private final long started = System.nanoTime();
		private final java.util.UUID correlation = java.util.UUID.randomUUID();
		private ValidatedHistoryControl control;

		private Recording(OrganisationChangeContext context, long initialRevision, StoredHistoryCursor cursor, LongSupplier advanceRevision) {
			this.context = Objects.requireNonNull(context); this.initialRevision = initialRevision;
			this.cursor = cursor; this.advanceRevision = advanceRevision;
		}

		public void requireCompatible(OrganisationChangeContext repeated) {
			if (!context.equals(repeated)) fail(new IllegalStateException("Conflicting organisation change context"));
		}

		public void bindActor(OrganisationChangeActor actor) {
			try {
				requireOpen();
				context = context.bindActor(actor);
			}
			catch (RuntimeException exception) { fail(exception); }
		}

		public void record(OrganisationHistoryEvent event) {
			try {
				requireOpen();
				if (cursor == null) throw new IllegalStateException("Ordinary history requires completed setup");
				if (context.actor() == null) throw new IllegalStateException("Bind the local authentication actor before recording");
				if (context.targetChangeSetId() != null) throw new IllegalStateException("Control history requires a validated control transition");
				events.add(Objects.requireNonNull(event, "Semantic event is required"));
			}
			catch (RuntimeException exception) { fail(exception); }
		}

		public void recordControl(ValidatedHistoryControl transition) {
			try {
				requireOpen();
				if(transition==null||transition.recording!=this||control!=null||!events.isEmpty()||cursor==null
						||transition.revision!=initialRevision||!context.equals(transition.context)||transition.events.isEmpty())
					throw new IllegalStateException("Control transition is not bound to this recording");
				control=transition;events.addAll(transition.events);
			}catch(RuntimeException exception){fail(exception);}
		}

		/** A reserved result for receipts; database advancement occurs only during beforeCommit. */
		public long currentRevision() { return events.isEmpty() ? initialRevision : Math.incrementExact(initialRevision); }

		@Override
		public void beforeCommit(boolean readOnly) {
			try {
				requireOpen();
				finalizing = true;
				if (events.isEmpty()) return;
				if (readOnly) throw new IllegalStateException("Cannot finalize history in a read-only transaction");
				entityManager.flush();
				long revision = advanceRevision.getAsLong();
				if (revision != currentRevision()) throw new IllegalStateException("Unexpected organisation revision during history finalisation");
				entityManager.flush();
				var encoded = events.stream().map(codec::encode).toList();
				var actor = context.actor();
				var kind=control==null?OrganisationChangeKind.ORDINARY:control.kind;
				var draft=new OrganisationChangeSetDraft(revision, clock.instant(), actor.id(), actor.displayName(),
						kind, context.source(), context.commandId(), context.importPreviewId(), context.receiptId(),
						control==null?cursor.activeChangeSetId():control.parentId,kind==OrganisationChangeKind.UNDO?context.targetChangeSetId():null,
						kind==OrganisationChangeKind.REDO?context.targetChangeSetId():null,context.importSummary()==null?Map.of():context.importSummary().arguments());
				var change=control==null?store.appendChangeSet(draft,encoded):store.appendChangeSet(control.changeSetId,draft,encoded,control.rangeItemId);
				store.updateCursor(initialRevision, new StoredHistoryCursor(revision, control==null?change.id():control.activeId, control==null?null:control.redoId));
				if(control==null)checkpoints.getObject().maybeCheckpointAfterOrdinary(revision);
			}
			catch (RuntimeException | Error exception) { failed = true; markRollbackOnly(); throw exception; }
		}

		private void requireOpen() {
			if (failed || finalizing) throw new IllegalStateException("Organisation history recording is closed");
		}

		@Override public void afterCompletion(int status) {
			if(events.isEmpty())return;
			String operation=control!=null?control.kind.name().toLowerCase(java.util.Locale.ROOT):
				(context.source()==OrganisationChangeSource.CSV_USER_IMPORT||context.source()==OrganisationChangeSource.ORGANISATION_JSON_IMPORT?"import":"ordinary");
			OrganisationHistoryDiagnostics.log(operation,status==STATUS_COMMITTED?"COMMITTED":"ROLLED_BACK",
				status==STATUS_COMMITTED?currentRevision():initialRevision,events.size(),started,
				control!=null&&context.receiptId()!=null?context.receiptId():correlation);
		}

		private void fail(RuntimeException exception) {
			failed = true;
			markRollbackOnly();
			throw exception;
		}
	}
}

package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.OidcIdentity;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

@SpringBootTest
@ConfiguredApplicationTest
@Import(OrganisationHistoryRecorderComponentTests.FixedClock.class)
class OrganisationHistoryRecorderComponentTests extends PostgresIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
	private static final OrganisationChangeActor ACTOR = new OrganisationChangeActor(UUID.randomUUID(), "Original actor");
	private static final OrganisationChangeContext CONTEXT = new OrganisationChangeContext(ACTOR,
			OrganisationChangeSource.ADMINISTRATOR_EDIT, UUID.randomUUID(), null, null, null);
	@Autowired OrganisationWriteGuard guard;
	@Autowired OrganisationHistoryStore store;
	@Autowired OrganisationChangeContextFactory contexts;
	@Autowired PlatformTransactionManager transactions;
	@Autowired EntityManager entityManager;
	@Autowired JdbcTemplate jdbc;
	@Autowired TeamRepository teams;
	@Autowired ApplicationSetupRepository setup;
	private UUID teamId;

	@BeforeEach
	void seedTeam() {
		jdbc.update("DELETE FROM team");
		teamId = teams.saveAndFlush(Team.create("Before", "#123456")).getId();
	}

	@Test
	void nestedLocksBufferOneChangeSetInCallOrderAndReserveOneRevision() {
		UUID baseline = store.loadCursor().orElseThrow().activeChangeSetId();
		transaction().executeWithoutResult(status -> {
			var first = guard.lock(CONTEXT);
			assertThat(first.currentRevision()).isZero();
			first.record(rename("Before", "Middle"));
			assertThat(first.currentRevision()).isEqualTo(1);
			assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
			guard.lock(new OrganisationChangeContext(ACTOR, CONTEXT.source(), CONTEXT.commandId(), null, null, null))
					.record(rename("Middle", "After"));
			assertThat(first.currentRevision()).isEqualTo(1);
		});
		var changes = store.pageBeforeRevision(null, 10);
		assertThat(changes).hasSize(2);
		var change = changes.getFirst();
		assertThat(change.revision()).isEqualTo(1);
		assertThat(change.kind()).isEqualTo(OrganisationChangeKind.ORDINARY);
		assertThat(change.source()).isEqualTo(CONTEXT.source());
		assertThat(change.actorId()).isEqualTo(ACTOR.id());
		assertThat(change.actorDisplayName()).isEqualTo("Original actor");
		assertThat(change.commandId()).isEqualTo(CONTEXT.commandId());
		assertThat(change.parentChangeSetId()).isEqualTo(baseline);
		assertThat(change.committedAt()).isEqualTo(NOW);
		assertThat(change.id().version()).isEqualTo(7);
		var codec = new OrganisationHistoryEventCodec();
		assertThat(store.findEvents(change.id()).stream().map(codec::decode)).containsExactly(
				event("Before", "Middle"), event("Middle", "After"));
		assertThat(store.loadCursor()).contains(new StoredHistoryCursor(1, change.id(), null));
		assertThat(revision()).isEqualTo(1);
		assertThat(teams.findById(teamId).orElseThrow().getName()).isEqualTo("After");
	}

	@Test
	void separateTransactionsCreateParentLinkedOrdinaryChanges() {
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(rename("Before", "Middle")));
		var first = store.pageBeforeRevision(null, 1).getFirst();
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(rename("Middle", "After")));
		var second = store.pageBeforeRevision(null, 1).getFirst();
		assertThat(second.revision()).isEqualTo(2);
		assertThat(second.parentChangeSetId()).isEqualTo(first.id());
	}

	@Test
	void noEventsPreserveRevisionLedgerAndRedoPointer() {
		var original = store.loadCursor();
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT));
		assertThat(store.loadCursor()).isEqualTo(original);
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
		assertThat(revision()).isZero();
	}

	@Test
	void firstLockRefreshesASetupEntityCachedBeforeAnotherTransactionCommitted() {
		transaction().executeWithoutResult(status -> {
			var cached = setup.findSingleton().orElseThrow();
			assertThat(cached.getOrganisationRevision()).isZero();
			var independent = transaction();
			independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
			independent.executeWithoutResult(inner -> guard.lock(CONTEXT).record(rename("Before", "Middle")));
			assertThat(cached.getOrganisationRevision()).isZero();
			guard.lock(CONTEXT).record(rename("Middle", "After"));
		});
		assertThat(revision()).isEqualTo(2);
		assertThat(store.loadCursor().orElseThrow().revision()).isEqualTo(2);
	}

	@Test
	void noOpAndFailedWritesKeepRedoButCommittedOrdinaryWriteClearsIt() {
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(rename("Before", "Middle")));
		var ordinary = store.pageBeforeRevision(null, 1).getFirst();
		transaction().executeWithoutResult(status -> {
			guard.lock();
			rename("Middle", "Before");
			var control = new OrganisationChangeSetDraft(2, NOW, ACTOR.id(), ACTOR.displayName(), OrganisationChangeKind.UNDO,
					OrganisationChangeSource.UNDO, null, null, null, ordinary.parentChangeSetId(), ordinary.id(), null, Map.of());
			store.appendChangeSet(control, List.of(new OrganisationHistoryEventCodec().encode(event("Middle", "Before"))));
			jdbc.update("UPDATE application_setup SET organisation_revision=2 WHERE id=1");
			store.updateCursor(1, new StoredHistoryCursor(2, ordinary.parentChangeSetId(), ordinary.id()));
		});
		var undone = store.loadCursor();
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT));
		assertThat(store.loadCursor()).isEqualTo(undone);
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(rename("Before", "Failed"));
			throw new IllegalArgumentException("failed ordinary command");
		})).isInstanceOf(IllegalArgumentException.class);
		assertThat(store.loadCursor()).isEqualTo(undone);
		transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(rename("Before", "After")));
		var replacement = store.pageBeforeRevision(null, 1).getFirst();
		assertThat(replacement.revision()).isEqualTo(3);
		assertThat(replacement.parentChangeSetId()).isEqualTo(ordinary.parentChangeSetId());
		assertThat(store.loadCursor()).contains(new StoredHistoryCursor(3, replacement.id(), null));
		assertThat(store.findChangeSet(ordinary.id())).isPresent();
	}

	@Test
	void authenticationActorCannotBeReboundEvenBeforeAnyEvent() {
		var authentication = contexts.authentication(new OidcIdentity("issuer", "subject", "actor@example.com", true, "Claim", null, null));
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			var write = guard.lock(authentication);
			write.bindActor(ACTOR);
			assertThatThrownBy(() -> write.bindActor(ACTOR)).isInstanceOf(IllegalStateException.class);
		})).isInstanceOf(RuntimeException.class);
		assertUnchanged();
	}

	@Test
	void controlContextsCannotAccidentallyCreateOrdinaryLedgerEntries() {
		var context = new OrganisationChangeContext(ACTOR, OrganisationChangeSource.UNDO, null, null, null, UUID.randomUUID());
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> guard.lock(context).record(rename("Before", "After"))))
				.isInstanceOf(IllegalStateException.class);
		assertUnchanged();
	}

	@ParameterizedTest
	@ValueSource(strings = { "actor", "source", "command", "preview", "receipt" })
	void conflictingNestedContextsFailTheWholeTransactionEvenWhenCaught(String field) {
		var conflict = new OrganisationChangeContext(field.equals("actor") ? new OrganisationChangeActor(UUID.randomUUID(), "Other") : ACTOR,
				field.equals("source") ? OrganisationChangeSource.SELF_SERVICE_EDIT : CONTEXT.source(),
				field.equals("command") ? UUID.randomUUID() : CONTEXT.commandId(),
				field.equals("preview") ? UUID.randomUUID() : null, field.equals("receipt") ? UUID.randomUUID() : null, null);
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(rename("Before", "After"));
			assertThatThrownBy(() -> guard.lock(conflict)).isInstanceOf(IllegalStateException.class);
		})).isInstanceOf(RuntimeException.class);
		assertUnchanged();
	}

	@Test
	void persistenceContextClearDoesNotLoseTheRecorderOrRevisionAdvance() {
		transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(rename("Before", "Middle"));
			entityManager.flush();
			entityManager.clear();
			guard.lock(CONTEXT).record(rename("Middle", "After"));
		});
		assertThat(revision()).isEqualTo(1);
		assertThat(store.findEvents(store.pageBeforeRevision(null, 1).getFirst().id())).hasSize(2);
	}

	@ParameterizedTest
	@ValueSource(strings = { "event", "cursor", "encoding" })
	void finalisationFailureRollsBackDirtyTeamRevisionEnvelopeAndEveryEvent(String failure) {
		if (failure.equals("event")) jdbc.execute("ALTER TABLE organisation_change_event ADD CONSTRAINT test_reject_event CHECK (event_sequence < 1)");
		if (failure.equals("cursor")) jdbc.execute("ALTER TABLE organisation_history_cursor ADD CONSTRAINT test_reject_cursor CHECK (revision = 0)");
		try {
			assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
				var write = guard.lock(CONTEXT);
				write.record(rename("Before", "Middle"));
				var second = rename("Middle", "After");
				write.record(failure.equals("encoding") ? new TeamHistoryEvent.DetailsChanged(second.previous(), second.current(),
						Map.of("label", "x".repeat(OrganisationHistoryEventCodec.MAX_PAYLOAD_BYTES))) : second);
			})).isInstanceOf(RuntimeException.class);
			assertUnchanged();
		}
		finally {
			if (failure.equals("event")) jdbc.execute("ALTER TABLE organisation_change_event DROP CONSTRAINT test_reject_event");
			if (failure.equals("cursor")) jdbc.execute("ALTER TABLE organisation_history_cursor DROP CONSTRAINT test_reject_cursor");
		}
	}

	@Test
	void exceptionAfterRecorderFinalisationRollsBackLiveStateAndHistory() {
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(rename("Before", "After"));
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override public void beforeCommit(boolean readOnly) {
					assertThat(store.pageBeforeRevision(null, 10)).hasSize(2);
					throw new IllegalStateException("later finalisation failed");
				}
			});
		})).isInstanceOf(IllegalStateException.class).hasMessage("later finalisation failed");
		assertUnchanged();
	}

	@Test
	void exceptionInCommandAfterRecordingLeavesNoCommittedHistory() {
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			guard.lock(CONTEXT).record(rename("Before", "After"));
			throw new IllegalArgumentException("command failed");
		})).isInstanceOf(IllegalArgumentException.class);
		assertUnchanged();
	}

	@Test
	void authenticationBindsActorBeforeFirstEventAndRejectsRebinding() {
		var authentication = contexts.authentication(new OidcIdentity("issuer", "subject", "actor@example.com", true, "Claim", null, null));
		transaction().executeWithoutResult(status -> {
			var write = guard.lock(authentication);
			write.bindActor(ACTOR);
			guard.lock(authentication.bindActor(ACTOR)).record(rename("Before", "After"));
		});
		assertThat(store.pageBeforeRevision(null, 1).getFirst().actorId()).isEqualTo(ACTOR.id());
		assertThat(store.pageBeforeRevision(null, 1).getFirst().source()).isEqualTo(OrganisationChangeSource.AUTHENTICATION);
	}

	@Test
	void unboundAuthenticationCannotRecordAndPoisonsTransactionEvenIfCaught() {
		var authentication = contexts.authentication(new OidcIdentity("issuer", "subject", "actor@example.com", true, "Claim", null, null));
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			var write = guard.lock(authentication);
			var event = rename("Before", "After");
			assertThatThrownBy(() -> write.record(event)).isInstanceOf(IllegalStateException.class);
		})).isInstanceOf(RuntimeException.class);
		assertUnchanged();
	}

	@Test
	void completedOrSuspendedWriteCannotRecordInAnotherTransaction() {
		var saved = new AtomicReference<OrganisationWrite>();
		transaction().executeWithoutResult(status -> {
			var write = guard.lock(CONTEXT);
			saved.set(write);
			var independent = transaction();
			independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
			independent.executeWithoutResult(inner -> assertThatThrownBy(() -> write.record(event("Before", "After")))
					.isInstanceOf(IllegalStateException.class));
			write.record(rename("Before", "After"));
		});
		assertThatThrownBy(() -> saved.get().record(event("After", "Later"))).isInstanceOf(IllegalStateException.class);
		assertThat(revision()).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	@SuppressWarnings("removal")
	void legacyAndSemanticWritesCannotBeMixedInEitherOrder(boolean legacyFirst) {
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
			if (legacyFirst) guard.lock().markChanged();
			var write = guard.lock(CONTEXT);
			write.record(rename("Before", "After"));
			if (!legacyFirst) write.markChanged();
		})).isInstanceOf(IllegalStateException.class);
		assertUnchanged();
	}

	@Test
	void incompleteSetupCannotCreateOrdinaryHistory() {
		jdbc.update("UPDATE application_setup SET step='PROFILE' WHERE id=1");
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(event("Before", "After"))))
				.isInstanceOf(IllegalStateException.class);
		assertThat(revision()).isZero();
	}

	@Test
	void missingBaselineOrMismatchedCursorFailsBeforeRecording() {
		jdbc.update("UPDATE application_setup SET organisation_revision=2 WHERE id=1");
		assertThatThrownBy(() -> transaction().executeWithoutResult(status -> guard.lock(CONTEXT).record(event("Before", "After"))))
				.isInstanceOf(IllegalStateException.class);
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
	}

	@Test
	void readOnlyTransactionsCannotAcquireSemanticWrites() {
		var readOnly = transaction();
		readOnly.setReadOnly(true);
		assertThatThrownBy(() -> readOnly.executeWithoutResult(status -> guard.lock(CONTEXT)))
				.isInstanceOf(IllegalStateException.class);
	}

	private TeamHistoryEvent.DetailsChanged rename(String previous, String current) {
		teams.findById(teamId).orElseThrow().updateDetails(current, "#123456");
		return event(previous, current);
	}
	private TeamHistoryEvent.DetailsChanged event(String previous, String current) {
		return new TeamHistoryEvent.DetailsChanged(new OrganisationHistoryState.Team(teamId, previous, "#123456"),
				new OrganisationHistoryState.Team(teamId, current, "#123456"), Map.of());
	}
	private TransactionTemplate transaction() { return new TransactionTemplate(transactions); }
	private long revision() { return jdbc.queryForObject("SELECT organisation_revision FROM application_setup WHERE id=1", Long.class); }
	private void assertUnchanged() {
		assertThat(teams.findById(teamId).orElseThrow().getName()).isEqualTo("Before");
		assertThat(revision()).isZero();
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_change_event", Long.class)).isZero();
		assertThat(store.loadCursor().orElseThrow().revision()).isZero();
	}
	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClock {
		@Bean @Primary Clock historyTestClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
	}
}

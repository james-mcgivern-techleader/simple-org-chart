package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.api.DatabaseConstraint;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;
import tools.jackson.databind.json.JsonMapper;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({ OrganisationHistoryStore.class, OrganisationHistoryStoreTests.Configuration.class })
class OrganisationHistoryStoreTests extends PostgresIntegrationTest {

	private static final UUID ACTOR = new UUID(0, 1);
	private static final UUID OTHER_ACTOR = new UUID(0, 2);
	private static final Instant TIME = Instant.parse("2026-12-02T10:11:12.123456Z");
	@Autowired OrganisationHistoryStore store;
	@Autowired NamedParameterJdbcTemplate jdbc;
	@Autowired PlatformTransactionManager transactions;
	private final OrganisationHistoryEventCodec codec = new OrganisationHistoryEventCodec();

	@Test
	void baselinePersistsPermanentFloorCheckpointAndInitialCursor() {
		var baseline = baseline();
		assertThat(baseline.id().version()).isEqualTo(7);
		assertThat(baseline.revision()).isZero();
		assertThat(baseline.kind()).isEqualTo(OrganisationChangeKind.BASELINE);
		assertThat(baseline.actorId()).isEqualTo(ACTOR);
		assertThat(baseline.actorDisplayName()).isEqualTo("Initial Owner");
		assertThat(baseline.committedAt()).isEqualTo(TIME);
		assertThat(store.findChangeSet(baseline.id())).contains(baseline);
		assertThat(store.findEvents(baseline.id())).isEmpty();
		var checkpoint = store.loadCheckpointAtOrBefore(0).orElseThrow();
		assertThat(checkpoint.revision()).isZero();
		assertThat(checkpoint.schemaVersion()).isEqualTo(1);
		assertThat(checkpoint.reason()).isEqualTo(CheckpointReason.BASELINE);
		assertThat(JsonMapper.builder().build().readTree(checkpoint.canonicalJson()).get("fragmentCount").asInt()).isEqualTo(1);
		assertThat(new String(store.pageCheckpointFragments(0, CheckpointReason.BASELINE, -1).getFirst().payload(), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("{\"setup\":\"COMPLETE\"}");
		assertThat(store.loadCursor()).contains(new StoredHistoryCursor(0, baseline.id(), null));
	}

	@Test
	void appendsOrderedEventsWithSnapshotMetadataAndKeysetPagination() {
		var baseline = baseline();
		var firstEvent = event(10, "Engineer");
		var secondEvent = event(11, "Manager");
		var first = store.appendChangeSet(draft(1, baseline.id()), List.of(firstEvent, secondEvent));
		var second = store.appendChangeSet(draft(2, first.id()), List.of(event(12, "Director")));

		assertThat(store.findChangeSet(first.id())).contains(first);
		assertThat(first.commandId()).isEqualTo(new UUID(0, 20));
		assertThat(first.importPreviewId()).isEqualTo(new UUID(0, 21));
		assertThat(first.receiptId()).isEqualTo(new UUID(0, 22));
		assertThat(first.summaryArguments()).containsEntry("label", "Imported roles");
		assertThat(store.findEvents(first.id()).stream().map(codec::decode).toList())
				.containsExactly(codec.decode(firstEvent), codec.decode(secondEvent));
		assertThat(jdbc.queryForList("SELECT subject_id FROM organisation_change_event WHERE change_set_id=:id ORDER BY event_sequence", Map.of("id", first.id()), UUID.class))
				.containsExactly(new UUID(0, 10), new UUID(0, 11));
		assertThat(store.pageBeforeRevision(null, 1)).containsExactly(second);
		assertThat(store.pageBeforeRevision(2L, 10)).containsExactly(first, baseline);
		assertThat(store.pageBeforeRevision(0L, 10)).isEmpty();
		assertThat(store.findChangeSet(UUID.randomUUID())).isEmpty();
		assertThatThrownBy(() -> store.pageBeforeRevision(null, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.pageBeforeRevision(null, 201)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void cursorUsesCompareAndSetAndRetainsOrdinaryControlRelationships() {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		store.updateCursor(0, new StoredHistoryCursor(1, ordinary.id(), null));
		var undo = store.appendChangeSet(control(2, baseline.id(), ordinary.id(), false), List.of(codec.encode(codec.decode(event(10, "Engineer")).inverse())));
		store.updateCursor(1, new StoredHistoryCursor(2, baseline.id(), ordinary.id()));
		assertThat(store.loadCursor()).contains(new StoredHistoryCursor(2, baseline.id(), ordinary.id()));
		assertThat(undo.undoesChangeSetId()).isEqualTo(ordinary.id());
		assertThatThrownBy(() -> store.updateCursor(1, new StoredHistoryCursor(2, ordinary.id(), null)))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void loadsLatestEligibleCheckpointAndPreservesMultipleReasons() {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		store.appendCheckpoint(1, CheckpointReason.PERIODIC, "{\"value\":1}");
		store.appendCheckpoint(1, CheckpointReason.PRE_IMPORT, "{\"value\":1}");
		store.appendChangeSet(draft(2, ordinary.id()), List.of(event(11, "Manager")));
		assertThat(store.loadCheckpointAtOrBefore(2).orElseThrow().revision()).isEqualTo(1);
		assertThat(store.loadCheckpointAtOrBefore(0).orElseThrow().reason()).isEqualTo(CheckpointReason.BASELINE);
		assertThat(store.loadCheckpointAtOrBefore(-1)).isEmpty();
		assertThatThrownBy(() -> store.appendCheckpoint(1, CheckpointReason.PERIODIC, "[]"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.appendCheckpoint(1, CheckpointReason.PERIODIC, "{\"data\":\"" + "x".repeat(16 * 1024 * 1024) + "\"}"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void retainsDeduplicatedVerifiedPhotoBytesWithoutMutableAliases() throws Exception {
		byte[] bytes = "processed-photo".getBytes(StandardCharsets.UTF_8);
		String digest = digest(bytes);
		store.putBlob(digest, bytes);
		store.putBlob(digest, bytes);
		bytes[0] ^= 1;
		byte[] restored = store.findBlob(digest).orElseThrow();
		assertThat(restored).isEqualTo("processed-photo".getBytes(StandardCharsets.UTF_8));
		restored[0] ^= 1;
		assertThat(store.findBlob(digest).orElseThrow()).isEqualTo("processed-photo".getBytes(StandardCharsets.UTF_8));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_blob", Map.of(), Long.class)).isEqualTo(1);
		assertThat(store.findBlob("0".repeat(64))).isEmpty();
		assertThatThrownBy(() -> store.putBlob(digest, bytes)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.putBlob(digest(new byte[0]), new byte[0])).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.putBlob(digest(new byte[196609]), new byte[196609])).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rangeRequestsAndTerminalItemsSurviveStoreReconstructionAndAreActorScoped() {
		var baseline = baseline();
		var first = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		var second = store.appendChangeSet(draft(2, first.id()), List.of(event(11, "Manager")));
		var receipt = receipt(ACTOR, 100, 2);
		store.appendRangeReceipt(receipt, List.of(second.id(), first.id()));
		store.appendRangeReceipt(receipt(OTHER_ACTOR, 101, 2), List.of(second.id()));
		assertThat(store.findRangeReceipt(ACTOR, receipt.idempotencyKey())).contains(receipt);
		assertThat(store.findRangeReceiptById(OTHER_ACTOR, receipt.id())).isEmpty();
		assertThat(store.findRangeItems(ACTOR, receipt.id())).extracting(StoredHistoryRangeItem::targetChangeSetId)
				.containsExactly(second.id(), first.id());
		assertThat(store.findRangeItems(OTHER_ACTOR, receipt.id())).isEmpty();
		var undo = store.appendChangeSet(control(3, first.id(), second.id(), false), List.of(codec.encode(codec.decode(event(11, "Manager")).inverse())));
		store.completeRangeItem(ACTOR, receipt.id(), 0, undo.id(), 3);
		store.failRangeItem(ACTOR, receipt.id(), 1, HistoryRangeItemStatus.STALE, "STALE_HEAD");
		var restarted = new OrganisationHistoryStore(jdbc, JsonMapper.builder().build());
		assertThat(restarted.findRangeItems(ACTOR, receipt.id())).extracting(StoredHistoryRangeItem::status)
				.containsExactly(HistoryRangeItemStatus.COMPLETED, HistoryRangeItemStatus.STALE);
		assertThat(restarted.findRangeItems(ACTOR, receipt.id()).getFirst().controlChangeSetId()).isEqualTo(undo.id());
		assertThatThrownBy(() -> store.completeRangeItem(ACTOR, receipt.id(), 0, undo.id(), 3)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void rejectsNoEventsAndMalformedPayloadsBeforeAppendingAnyEnvelope() {
		var baseline = baseline();
		assertThatThrownBy(() -> store.appendChangeSet(draft(1, baseline.id()), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.appendChangeSet(draft(1, baseline.id()), List.of(new EncodedHistoryEvent("job-role.created", 1, "{}"))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(store.pageBeforeRevision(null, 10)).containsExactly(baseline);
	}

	@Test
	void actorDeletionDoesNotRemoveHistoryOrRangeReceipts() {
		jdbc.update("INSERT INTO app_user(id,full_name,email,onboarding_state) VALUES(:id,'Initial Owner','owner@example.test','PROVISIONED')", Map.of("id", ACTOR));
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		var receipt = receipt(ACTOR, 100, 1);
		store.appendRangeReceipt(receipt, List.of(ordinary.id()));
		jdbc.update("DELETE FROM app_user WHERE id=:id", Map.of("id", ACTOR));
		assertThat(store.findChangeSet(ordinary.id()).orElseThrow().actorDisplayName()).isEqualTo("Initial Owner");
		assertThat(store.findRangeReceipt(ACTOR, receipt.idempotencyKey())).contains(receipt);
	}

	@Test
	void firstImportCanCheckpointRevisionZeroWithoutReplacingBaseline() {
		baseline();
		store.appendCheckpoint(0, CheckpointReason.PRE_IMPORT, "{\"setup\":\"COMPLETE\"}");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint WHERE revision=0", Map.of(), Long.class)).isEqualTo(2);
		assertThat(store.loadCheckpointAtOrBefore(0).orElseThrow().reason()).isEqualTo(CheckpointReason.BASELINE);
	}

	@Test
	void repeatedBaselineCannotOverwritePermanentState() {
		baseline();
		assertThatThrownBy(this::baseline).isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(error -> assertThat(DatabaseConstraint.name(error)).contains("ux_history_revision"));
	}

	@Test
	void readsUnknownEventVersionsWithoutSilentlyReinterpretingThem() {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		jdbc.update("UPDATE organisation_change_event SET schema_version=99,stable_type='future.event' WHERE change_set_id=:id", Map.of("id", ordinary.id()));
		var restored = store.findEvents(ordinary.id()).getFirst();
		assertThat(restored.schemaVersion()).isEqualTo(99);
		assertThat(restored.stableType()).isEqualTo("future.event");
		assertThatThrownBy(() -> codec.decode(restored)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void redoReferencesTheOriginalOrdinaryActionAndCompletesADurableRedoItem() {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		store.appendChangeSet(control(2, baseline.id(), ordinary.id(), false), List.of(codec.encode(codec.decode(event(10, "Engineer")).inverse())));
		var receipt = new StoredHistoryRangeReceipt(new UUID(0, 100), ACTOR, new UUID(0, 200), OrganisationChangeKind.REDO, "b".repeat(64), 2, TIME);
		store.appendRangeReceipt(receipt, List.of(ordinary.id()));
		var redo = store.appendChangeSet(control(3, baseline.id(), ordinary.id(), true), List.of(event(10, "Engineer")));
		store.completeRangeItem(ACTOR, receipt.id(), 0, redo.id(), 3);
		assertThat(redo.redoesChangeSetId()).isEqualTo(ordinary.id());
		assertThat(store.findRangeItems(ACTOR, receipt.id()).getFirst().status()).isEqualTo(HistoryRangeItemStatus.COMPLETED);
	}

	@Test
	void rejectsInvalidRangeRequestsAndForeignItemMutationWithoutWritingResults() {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		var receipt = receipt(ACTOR, 100, 1);
		assertThatThrownBy(() -> store.appendRangeReceipt(receipt, List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.appendRangeReceipt(receipt, List.of(ordinary.id(), ordinary.id()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.appendRangeReceipt(receipt, java.util.stream.IntStream.range(0, 101).mapToObj(i -> new UUID(0, i)).toList()))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(store.findRangeReceiptById(ACTOR, receipt.id())).isEmpty();
		store.appendRangeReceipt(receipt, List.of(ordinary.id()));
		assertThatThrownBy(() -> store.failRangeItem(OTHER_ACTOR, receipt.id(), 0, HistoryRangeItemStatus.FAILED, "UNSAFE_CHANGE"))
				.isInstanceOf(IllegalStateException.class);
		assertThat(store.findRangeItems(ACTOR, receipt.id()).getFirst().status()).isEqualTo(HistoryRangeItemStatus.UNSTARTED);
		store.failRangeItem(ACTOR, receipt.id(), 0, HistoryRangeItemStatus.FAILED, "UNSAFE_CHANGE");
		assertThat(store.findRangeItems(ACTOR, receipt.id()).getFirst().failureCode()).isEqualTo("UNSAFE_CHANGE");
		assertThatThrownBy(() -> store.failRangeItem(ACTOR, receipt.id(), 0, HistoryRangeItemStatus.FAILED, "UNSAFE_CHANGE"))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void transactionFailureRollsBackEnvelopeEventsCheckpointAndCursorTogether() {
		var transaction = new TransactionTemplate(transactions);
		assertThatThrownBy(() -> transaction.execute(status -> {
			var baseline = baseline();
			var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
			store.appendCheckpoint(1, CheckpointReason.PRE_IMPORT, "{}");
			store.updateCursor(0, new StoredHistoryCursor(1, ordinary.id(), null));
			throw new IllegalStateException("Simulated command failure");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(store.pageBeforeRevision(null, 10)).isEmpty();
		assertThat(store.loadCheckpointAtOrBefore(10)).isEmpty();
		assertThat(store.loadCursor()).isEmpty();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_change_event", Map.of(), Long.class)).isZero();
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("invalidDatabaseWrites")
	void databaseRejectsInvalidHistoryEvenWhenApplicationValidationIsBypassed(String name, String sql, String constraint) {
		var baseline = baseline();
		var ordinary = store.appendChangeSet(draft(1, baseline.id()), List.of(event(10, "Engineer")));
		var undo = store.appendChangeSet(control(2, baseline.id(), ordinary.id(), false), List.of(event(11, "Manager")));
		store.updateCursor(0, new StoredHistoryCursor(2, ordinary.id(), null));
		store.appendRangeReceipt(receipt(ACTOR, 100, 2), List.of(ordinary.id()));
		assertThatThrownBy(() -> jdbc.update(sql, Map.of("baseline", baseline.id(), "ordinary", ordinary.id(), "undo", undo.id())))
				.isInstanceOf(DataIntegrityViolationException.class)
				.satisfies(error -> assertThat(DatabaseConstraint.name(error)).contains(constraint));
	}

	static Stream<Arguments> invalidDatabaseWrites() {
		return Stream.of(
				Arguments.of("negative revision", "UPDATE organisation_change_set SET revision=-1 WHERE id=:ordinary", "ck_history_parent"),
				Arguments.of("duplicate revision", "UPDATE organisation_change_set SET revision=2 WHERE id=:ordinary", "ux_history_revision"),
				Arguments.of("baseline floor", "UPDATE organisation_change_set SET revision=4 WHERE id=:baseline", "ck_history_baseline"),
				Arguments.of("invalid kind", "UPDATE organisation_change_set SET kind='OTHER' WHERE id=:ordinary", "ck_history_kind"),
				Arguments.of("invalid source", "UPDATE organisation_change_set SET source='OTHER' WHERE id=:ordinary", "ck_history_source"),
				Arguments.of("undo source mismatch", "UPDATE organisation_change_set SET source='REDO' WHERE id=:undo", "ck_history_targets"),
				Arguments.of("missing undo target", "UPDATE organisation_change_set SET undoes_change_set_id=NULL WHERE id=:undo", "ck_history_targets"),
				Arguments.of("two targets", "UPDATE organisation_change_set SET redoes_change_set_id=:ordinary WHERE id=:undo", "ck_history_targets"),
				Arguments.of("baseline cannot be undone", "UPDATE organisation_change_set SET undoes_change_set_id=:baseline, target_revision=0 WHERE id=:undo", "fk_history_target"),
				Arguments.of("control cannot be a parent", "INSERT INTO organisation_change_set(id,revision,committed_at,actor_id,actor_display_name,kind,source,parent_change_set_id,parent_revision,summary_arguments) SELECT gen_random_uuid(),3,committed_at,actor_id,actor_display_name,'ORDINARY',source,:undo,2,summary_arguments FROM organisation_change_set WHERE id=:ordinary", "fk_history_parent"),
				Arguments.of("negative event sequence", "UPDATE organisation_change_event SET event_sequence=-1", "ck_history_event_sequence"),
				Arguments.of("zero event version", "UPDATE organisation_change_event SET schema_version=0", "ck_history_event_version"),
				Arguments.of("array event", "UPDATE organisation_change_event SET payload='[]'::jsonb", "ck_history_event_payload"),
				Arguments.of("oversize event", "UPDATE organisation_change_event SET payload=jsonb_build_object('data',repeat('x',1048576))", "ck_history_event_payload"),
				Arguments.of("duplicate sequence", "INSERT INTO organisation_change_event SELECT * FROM organisation_change_event LIMIT 1", "pk_organisation_change_event"),
				Arguments.of("checkpoint version", "UPDATE organisation_history_checkpoint SET schema_version=0", "ck_history_checkpoint_version"),
				Arguments.of("checkpoint reason", "UPDATE organisation_history_checkpoint SET reason='OTHER'", "ck_history_checkpoint_reason"),
				Arguments.of("baseline checkpoint floor", "UPDATE organisation_history_checkpoint SET revision=1", "ck_history_checkpoint_baseline"),
				Arguments.of("checkpoint payload", "UPDATE organisation_history_checkpoint SET payload='null'::jsonb", "ck_history_checkpoint_payload"),
				Arguments.of("checkpoint limit", "UPDATE organisation_history_checkpoint SET payload=jsonb_build_object('data',repeat('x',16777216))", "ck_history_checkpoint_payload"),
				Arguments.of("singleton cursor", "UPDATE organisation_history_cursor SET id=2", "ck_history_cursor_singleton"),
				Arguments.of("unknown cursor revision", "UPDATE organisation_history_cursor SET revision=100", "fk_history_cursor_revision"),
				Arguments.of("cursor redo baseline", "UPDATE organisation_history_cursor SET next_redo_change_set_id=:baseline", "fk_history_cursor_redo"),
				Arguments.of("duplicate receipt actor/key", "INSERT INTO organisation_history_range_receipt SELECT gen_random_uuid(),actor_id,idempotency_key,operation,request_fingerprint,expected_revision,created_at FROM organisation_history_range_receipt", "ux_history_range_actor_key"),
				Arguments.of("receipt operation", "UPDATE organisation_history_range_receipt SET operation='ORDINARY'", "ck_history_range_operation"),
				Arguments.of("receipt fingerprint", "UPDATE organisation_history_range_receipt SET request_fingerprint='bad'", "ck_history_range_fingerprint"),
				Arguments.of("negative item order", "UPDATE organisation_history_range_receipt_item SET item_index=-1", "ck_history_range_item_index"),
				Arguments.of("duplicate item order", "INSERT INTO organisation_history_range_receipt_item(receipt_id,item_index,operation,target_change_set_id,status) SELECT receipt_id,item_index,operation,target_change_set_id,status FROM organisation_history_range_receipt_item", "pk_history_range_item"),
				Arguments.of("completed item needs control", "UPDATE organisation_history_range_receipt_item SET status='COMPLETED'", "ck_history_range_item_result"),
				Arguments.of("ordinary cannot be a control", "UPDATE organisation_history_range_receipt_item SET status='COMPLETED',control_change_set_id=:ordinary,resulting_revision=1", "fk_history_range_item_control"),
				Arguments.of("control revision must match", "UPDATE organisation_history_range_receipt_item SET status='COMPLETED',control_change_set_id=:undo,resulting_revision=1", "fk_history_range_item_control"),
				Arguments.of("control operation must match", "UPDATE organisation_history_range_receipt_item SET operation='REDO'", "fk_history_range_item_receipt"),
				Arguments.of("failure code must be bounded", "UPDATE organisation_history_range_receipt_item SET status='FAILED',failure_code='person@example.test'", "ck_history_range_item_result"),
				Arguments.of("baseline cannot be range target", "UPDATE organisation_history_range_receipt_item SET target_change_set_id=:baseline", "fk_history_range_item_target"),
				Arguments.of("ledger delete restricted", "DELETE FROM organisation_change_set WHERE id=:baseline", "fk_history_parent"),
				Arguments.of("receipt delete restricted", "DELETE FROM organisation_history_range_receipt", "fk_history_range_item_receipt"),
				Arguments.of("bad digest", "INSERT INTO organisation_history_blob(digest,image_bytes) VALUES('bad','x'::bytea)", "ck_history_blob_digest"),
				Arguments.of("mismatched digest", "INSERT INTO organisation_history_blob(digest,image_bytes) VALUES(repeat('0',64),'x'::bytea)", "ck_history_blob_hash"),
				Arguments.of("empty blob", "INSERT INTO organisation_history_blob(digest,image_bytes) VALUES(encode(sha256(''::bytea),'hex'),''::bytea)", "ck_history_blob_length"),
				Arguments.of("oversize blob", "INSERT INTO organisation_history_blob(digest,image_bytes) SELECT encode(sha256(b),'hex'),b FROM (SELECT repeat('x',196609)::bytea b) bytes", "ck_history_blob_length"));
	}

	private StoredOrganisationChangeSet baseline() { return store.appendBaseline(ACTOR, "Initial Owner", TIME, "{\"setup\":\"COMPLETE\"}"); }
	private OrganisationChangeSetDraft draft(long revision, UUID parent) {
		return new OrganisationChangeSetDraft(revision, TIME.plusSeconds(revision), ACTOR, "Initial Owner", OrganisationChangeKind.ORDINARY,
				OrganisationChangeSource.ADMINISTRATOR_EDIT, new UUID(0, 20), new UUID(0, 21), new UUID(0, 22), parent, null, null, Map.of("label", "Imported roles"));
	}
	private OrganisationChangeSetDraft control(long revision, UUID parent, UUID target, boolean redo) {
		return new OrganisationChangeSetDraft(revision, TIME.plusSeconds(revision), ACTOR, "Initial Owner",
				redo ? OrganisationChangeKind.REDO : OrganisationChangeKind.UNDO, redo ? OrganisationChangeSource.REDO : OrganisationChangeSource.UNDO,
				null, null, null, parent, redo ? null : target, redo ? target : null, Map.of());
	}
	private EncodedHistoryEvent event(long id, String label) { return codec.encode(new JobRoleHistoryEvent.Created(new OrganisationHistoryState.JobRole(new UUID(0, id), label), Map.of())); }
	private StoredHistoryRangeReceipt receipt(UUID actor, long id, long revision) {
		return new StoredHistoryRangeReceipt(new UUID(0, id), actor, new UUID(0, 200), OrganisationChangeKind.UNDO, "a".repeat(64), revision, TIME);
	}
	private static String digest(byte[] bytes) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }

	@TestConfiguration
	static class Configuration {
		@Bean JsonMapper historyTestJsonMapper() { return JsonMapper.builder().build(); }
	}
}

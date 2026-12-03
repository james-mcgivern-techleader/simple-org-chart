package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.id.UuidV7Generator;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Transactional append-only ledger. Cursor and range results are explicitly mutable projections. */
@Repository
@Transactional(readOnly = true)
public class OrganisationHistoryStore {

	public static final int MAX_CHECKPOINT_BYTES = 16 * 1024 * 1024;
	public static final int MAX_BLOB_BYTES = 192 * 1024;
	public static final int MAX_PAGE_SIZE = 200;
	public static final int MAX_RANGE_SIZE = 100;

	private final NamedParameterJdbcTemplate jdbc;
	private final JsonMapper json;
	private final OrganisationHistoryEventCodec events = new OrganisationHistoryEventCodec();

	public OrganisationHistoryStore(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json.rebuild().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
	}

	@Transactional
	public StoredOrganisationChangeSet appendBaseline(UUID actorId, String actorDisplayName, Instant committedAt, String canonicalJson) {
		validateObject(canonicalJson, MAX_CHECKPOINT_BYTES);
		return appendBaseline(actorId, actorDisplayName, committedAt, () -> appendCheckpoint(0, CheckpointReason.BASELINE, canonicalJson));
	}

	@Transactional
	public StoredOrganisationChangeSet appendBaseline(UUID actorId, String actorDisplayName, Instant committedAt, OrganisationHistoryState state) {
		return appendBaseline(actorId, actorDisplayName, committedAt, () -> appendCheckpoint(0, CheckpointReason.BASELINE, state));
	}

	private StoredOrganisationChangeSet appendBaseline(UUID actorId, String actorDisplayName, Instant committedAt, Runnable checkpoint) {
		var draft = new OrganisationChangeSetDraft(0, committedAt, actorId, actorDisplayName, OrganisationChangeKind.BASELINE,
				OrganisationChangeSource.ADMINISTRATOR_EDIT, null, null, null, null, null, null, Map.of());
		var baseline = insertEnvelope(draft);
		checkpoint.run();
		exactlyOne(jdbc.update("""
				INSERT INTO organisation_history_cursor(id,revision,active_change_set_id,active_revision)
				VALUES(1,0,:id,0)
				""", Map.of("id", baseline.id())));
		return baseline;
	}

	@Transactional
	public StoredOrganisationChangeSet appendChangeSet(OrganisationChangeSetDraft draft, List<EncodedHistoryEvent> encodedEvents) {
		return appendChangeSet(UuidV7Generator.generate(),draft,encodedEvents);
	}

	@Transactional
	public StoredOrganisationChangeSet appendChangeSet(UUID id, OrganisationChangeSetDraft draft, List<EncodedHistoryEvent> encodedEvents) {
		return appendChangeSet(id,draft,encodedEvents,null);
	}

	@Transactional
	public StoredOrganisationChangeSet appendChangeSet(UUID id, OrganisationChangeSetDraft draft, List<EncodedHistoryEvent> encodedEvents, UUID rangeItemId) {
		Objects.requireNonNull(draft);
		var immutableEvents = List.copyOf(encodedEvents);
		if (draft.kind() == OrganisationChangeKind.BASELINE || immutableEvents.isEmpty()) {
			throw new IllegalArgumentException("Post-baseline change sets require at least one event");
		}
		// Validate the entire payload before writing an envelope; derive indexed subjects from typed semantics.
		var subjects = immutableEvents.stream().map(events::decode).map(OrganisationHistoryEvent::subject).toList();
		var changeSet = insertEnvelope(Objects.requireNonNull(id),draft,rangeItemId);
		for (int sequence = 0; sequence < immutableEvents.size(); sequence++) {
			var event = immutableEvents.get(sequence);
			var subject = subjects.get(sequence);
			exactlyOne(jdbc.update("""
					INSERT INTO organisation_change_event(change_set_id,event_sequence,stable_type,schema_version,subject_type,subject_id,payload)
					VALUES(:id,:sequence,:type,:version,:subjectType,:subjectId,CAST(:payload AS jsonb))
					""", new MapSqlParameterSource().addValue("id", changeSet.id()).addValue("sequence", sequence)
					.addValue("type", event.stableType()).addValue("version", event.schemaVersion())
					.addValue("subjectType", subject.type()).addValue("subjectId", subject.id()).addValue("payload", event.payload())));
		}
		return changeSet;
	}

	private StoredOrganisationChangeSet insertEnvelope(OrganisationChangeSetDraft draft) {
		return insertEnvelope(UuidV7Generator.generate(),draft);
	}

	private StoredOrganisationChangeSet insertEnvelope(UUID id,OrganisationChangeSetDraft draft) {
		return insertEnvelope(id,draft,null);
	}

	private StoredOrganisationChangeSet insertEnvelope(UUID id,OrganisationChangeSetDraft draft,UUID rangeItemId) {
		String summary = json.writeValueAsString(draft.summaryArguments());
		validateObject(summary, OrganisationHistoryEventCodec.MAX_PAYLOAD_BYTES);
		UUID target = draft.undoesChangeSetId() != null ? draft.undoesChangeSetId() : draft.redoesChangeSetId();
		Long parentRevision = draft.parentChangeSetId() == null ? null : requiredChangeSet(draft.parentChangeSetId()).revision();
		Long targetRevision = target == null ? null : requiredChangeSet(target).revision();
		var parameters = new MapSqlParameterSource().addValue("id", id).addValue("revision", draft.revision())
				.addValue("committed", Timestamp.from(draft.committedAt())).addValue("actor", draft.actorId())
				.addValue("actorName", draft.actorDisplayName()).addValue("kind", draft.kind().name()).addValue("source", draft.source().name())
				.addValue("command", draft.commandId()).addValue("preview", draft.importPreviewId()).addValue("receipt", draft.receiptId())
				.addValue("parent", draft.parentChangeSetId()).addValue("parentRevision", parentRevision)
				.addValue("undoes", draft.undoesChangeSetId()).addValue("redoes", draft.redoesChangeSetId())
				.addValue("targetRevision", targetRevision).addValue("summary", summary).addValue("rangeItem",rangeItemId);
		exactlyOne(jdbc.update("""
				INSERT INTO organisation_change_set(id,revision,committed_at,actor_id,actor_display_name,kind,source,command_id,
				    import_preview_id,receipt_id,parent_change_set_id,parent_revision,undoes_change_set_id,redoes_change_set_id,target_revision,summary_arguments,range_receipt_item_id)
				VALUES(:id,:revision,:committed,:actor,:actorName,:kind,:source,:command,:preview,:receipt,:parent,:parentRevision,
				    :undoes,:redoes,:targetRevision,CAST(:summary AS jsonb),:rangeItem)
				""", parameters));
		return requiredChangeSet(id);
	}

	public Optional<StoredOrganisationChangeSet> findChangeSet(UUID id) {
		return jdbc.query("SELECT * FROM organisation_change_set WHERE id=:id", Map.of("id", id), this::changeSet).stream().findFirst();
	}

	public Optional<StoredOrganisationChangeSet> findChangeSetAtRevision(long revision) {
		return jdbc.query("SELECT * FROM organisation_change_set WHERE revision=:revision", Map.of("revision", revision), this::changeSet).stream().findFirst();
	}

	public Optional<StoredOrganisationChangeSet> findAtOrBefore(Instant instant) {
		return jdbc.query("SELECT * FROM organisation_change_set WHERE committed_at<=:instant ORDER BY committed_at DESC,revision DESC LIMIT 1",
				Map.of("instant", Timestamp.from(instant.truncatedTo(java.time.temporal.ChronoUnit.MICROS))), this::changeSet).stream().findFirst();
	}

	List<StoredOrganisationChangeSet> pageAfterRevision(long after, long through) {
		return List.copyOf(jdbc.query("SELECT * FROM organisation_change_set WHERE revision>:after AND revision<=:through ORDER BY revision LIMIT :limit",
				Map.of("after", after, "through", through, "limit", MAX_PAGE_SIZE), this::changeSet));
	}

	/** Metadata checks include the checkpoint prefix: an unknown reader or a sequence gap must never be hidden by a snapshot. */
	String eventLayoutProblem(long through) {
		Long invalid = jdbc.queryForObject("""
				SELECT count(*) FROM (
				  SELECT c.revision, count(e.event_sequence) AS event_count, min(e.event_sequence) AS first, max(e.event_sequence) AS last
				  FROM organisation_change_set c LEFT JOIN organisation_change_event e ON e.change_set_id=c.id
				  WHERE c.revision<=:through GROUP BY c.id,c.revision
				) layouts WHERE (revision=0 AND event_count<>0) OR
				(revision>0 AND (event_count=0 OR first<>0 OR last<>event_count-1))
				""", Map.of("through", through), Long.class);
		if (invalid != 0) return "EVENT_SEQUENCE";
		var supported = jdbc.query("""
				SELECT DISTINCT e.stable_type,e.schema_version FROM organisation_change_event e
				JOIN organisation_change_set c ON c.id=e.change_set_id WHERE c.revision<=:through
				""", Map.of("through", through), (rs,row) -> {
			try { events.requireSupported(rs.getString("stable_type"), rs.getInt("schema_version")); return true; }
			catch (IllegalArgumentException exception) { return false; }
		});
		return supported.contains(false) ? "EVENT_CONTRACT" : null;
	}

	long countOrdinaryChanges(long after, long through) {
		return jdbc.queryForObject("SELECT count(*) FROM organisation_change_set WHERE kind='ORDINARY' AND revision>:after AND revision<=:through",
				Map.of("after", after, "through", through), Long.class);
	}

	public List<EncodedHistoryEvent> findEvents(UUID changeSetId) {
		// Reading is deliberately version-neutral; replay decides whether a reader exists for each envelope.
		return List.copyOf(jdbc.query("""
				SELECT stable_type,schema_version,payload FROM organisation_change_event
				WHERE change_set_id=:id ORDER BY event_sequence
				""", Map.of("id", changeSetId), (rs, row) -> new EncodedHistoryEvent(rs.getString("stable_type"),
				rs.getInt("schema_version"), rs.getString("payload"))));
	}

	/** Small pages bound transient payload memory even for a bulk change with many events. */
	List<SequencedHistoryEvent> pageEvents(UUID changeSetId, int afterSequence) {
		return List.copyOf(jdbc.query("""
				SELECT event_sequence,stable_type,schema_version,payload FROM organisation_change_event
				WHERE change_set_id=:id AND event_sequence>:after ORDER BY event_sequence LIMIT 16
				""",Map.of("id",changeSetId,"after",afterSequence),(rs,row)->new SequencedHistoryEvent(rs.getInt("event_sequence"),
						new EncodedHistoryEvent(rs.getString("stable_type"),rs.getInt("schema_version"),rs.getString("payload")))));
	}

	record SequencedHistoryEvent(int sequence, EncodedHistoryEvent event) { }

	public List<StoredOrganisationChangeSet> pageBeforeRevision(Long beforeRevision, int limit) {
		if (limit < 1 || limit > MAX_PAGE_SIZE || (beforeRevision != null && beforeRevision < 0)) {
			throw new IllegalArgumentException("Invalid history page boundary or size");
		}
		String where = beforeRevision == null ? "" : " WHERE revision<:before";
		return List.copyOf(jdbc.query("SELECT * FROM organisation_change_set" + where + " ORDER BY revision DESC LIMIT :limit",
				new MapSqlParameterSource().addValue("before", beforeRevision).addValue("limit", limit), this::changeSet));
	}

	@Transactional
	public void appendCheckpoint(long revision, CheckpointReason reason, String canonicalJson) {
		Objects.requireNonNull(reason);
		validateObject(canonicalJson, MAX_CHECKPOINT_BYTES);
		appendManifest(revision, reason, OrganisationHistoryStateCodec.writeJson(canonicalJson, fragment -> appendFragment(revision, reason, fragment)));
	}

	@Transactional
	public void appendCheckpoint(long revision, CheckpointReason reason, OrganisationHistoryState state) {
		Objects.requireNonNull(reason);
		appendManifest(revision, reason, new OrganisationHistoryStateCodec().write(state, fragment -> appendFragment(revision, reason, fragment)));
	}

	private void appendManifest(long revision, CheckpointReason reason, String canonicalJson) {
		validateObject(canonicalJson, OrganisationHistoryStateCodec.MAX_MANIFEST_BYTES);
		exactlyOne(jdbc.update("""
				INSERT INTO organisation_history_checkpoint(revision,reason,schema_version,payload)
				VALUES(:revision,:reason,1,CAST(:payload AS jsonb))
				""", Map.of("revision", revision, "reason", reason.name(), "payload", canonicalJson)));
	}

	private void appendFragment(long revision, CheckpointReason reason, HistoryCheckpointFragment fragment) {
		exactlyOne(jdbc.update("""
				INSERT INTO organisation_history_checkpoint_fragment(revision,reason,fragment_index,schema_version,byte_length,sha256,payload)
				VALUES(:revision,:reason,:index,:version,:length,:sha,:payload)
				""", Map.of("revision",revision,"reason",reason.name(),"index",fragment.index(),"version",fragment.schemaVersion(),
				"length",fragment.byteLength(),"sha",fragment.sha256(),"payload",fragment.payload())));
	}

	/** One bounded fragment per page; readers verify the final empty page as well as every index. */
	List<HistoryCheckpointFragment> pageCheckpointFragments(long revision, CheckpointReason reason, long afterIndex) {
		if (revision < 0 || afterIndex < -1) throw new IllegalArgumentException("Invalid checkpoint fragment boundary");
		return List.copyOf(jdbc.query("""
				SELECT fragment_index,schema_version,byte_length,sha256,payload FROM organisation_history_checkpoint_fragment
				WHERE revision=:revision AND reason=:reason AND fragment_index>:after ORDER BY fragment_index LIMIT 1
				""", Map.of("revision",revision,"reason",reason.name(),"after",afterIndex), (rs,row) ->
				new HistoryCheckpointFragment(rs.getLong("fragment_index"),rs.getInt("schema_version"),rs.getInt("byte_length"),rs.getString("sha256"),rs.getBytes("payload"))));
	}

	public Optional<StoredHistoryCheckpoint> loadCheckpointAtOrBefore(long revision) {
		return jdbc.query("""
				SELECT revision,reason,schema_version,payload FROM organisation_history_checkpoint WHERE revision<=:revision
				ORDER BY revision DESC, CASE WHEN reason='BASELINE' THEN 0 ELSE 1 END, reason LIMIT 1
				""", Map.of("revision", revision), (rs, row) -> new StoredHistoryCheckpoint(rs.getLong("revision"),
				CheckpointReason.valueOf(rs.getString("reason")), rs.getInt("schema_version"), rs.getString("payload"))).stream().findFirst();
	}

	Optional<StoredHistoryCheckpoint> findCheckpoint(long revision, CheckpointReason reason) {
		return jdbc.query("SELECT revision,reason,schema_version,payload FROM organisation_history_checkpoint WHERE revision=:revision AND reason=:reason",
				Map.of("revision", revision, "reason", reason.name()), (rs,row) -> new StoredHistoryCheckpoint(rs.getLong("revision"),
						CheckpointReason.valueOf(rs.getString("reason")),rs.getInt("schema_version"),rs.getString("payload"))).stream().findFirst();
	}

	@Transactional
	public void putBlob(String digest, byte[] bytes) {
		Objects.requireNonNull(digest);
		byte[] snapshot = bytes.clone();
		if (!digest.matches("[0-9a-f]{64}") || snapshot.length < 1 || snapshot.length > MAX_BLOB_BYTES
				|| !digest.equals(sha256(snapshot))) throw new IllegalArgumentException("Invalid history blob digest or size");
		int inserted = jdbc.update("""
				INSERT INTO organisation_history_blob(digest,image_bytes) VALUES(:digest,:bytes) ON CONFLICT(digest) DO NOTHING
				""", Map.of("digest", digest, "bytes", snapshot));
		if (inserted == 0) {
			if (!Arrays.equals(snapshot, findBlob(digest).orElseThrow(() -> new IllegalStateException("Retained blob disappeared")))) {
				throw new IllegalStateException("Retained blob content does not match its digest");
			}
		}
		else exactlyOne(inserted);
	}

	public Optional<byte[]> findBlob(String digest) {
		return jdbc.query("SELECT image_bytes FROM organisation_history_blob WHERE digest=:digest", Map.of("digest", digest),
				(rs, row) -> rs.getBytes("image_bytes")).stream().findFirst();
	}

	public Optional<StoredHistoryCursor> loadCursor() {
		return jdbc.query("SELECT revision,active_change_set_id,next_redo_change_set_id FROM organisation_history_cursor WHERE id=1",
				Map.of(), (rs, row) -> new StoredHistoryCursor(rs.getLong("revision"), uuid(rs, "active_change_set_id"),
						uuid(rs, "next_redo_change_set_id"))).stream().findFirst();
	}

	/** Read both mutable revisions in one MVCC snapshot, independently of any cached setup entity. */
	public Optional<StoredHistoryCursorSnapshot> loadCursorSnapshot() {
		return jdbc.query("""
				SELECT setup.organisation_revision, cursor.revision AS cursor_revision,
				    cursor.active_change_set_id, cursor.next_redo_change_set_id
				FROM application_setup setup LEFT JOIN organisation_history_cursor cursor ON cursor.id=setup.id
				WHERE setup.id=1
				""", Map.of(), (rs, row) -> {
			Long revision = rs.getObject("cursor_revision", Long.class);
			var cursor = revision == null ? null : new StoredHistoryCursor(revision, uuid(rs, "active_change_set_id"),
					uuid(rs, "next_redo_change_set_id"));
			return new StoredHistoryCursorSnapshot(rs.getLong("organisation_revision"), cursor);
		}).stream().findFirst();
	}

	@Transactional
	public void updateCursor(long expectedRevision, StoredHistoryCursor cursor) {
		Objects.requireNonNull(cursor);
		if (expectedRevision < 0 || cursor.revision() <= expectedRevision) throw new IllegalArgumentException("Cursor must advance");
		long activeRevision = requiredChangeSet(cursor.activeChangeSetId()).revision();
		exactlyOne(jdbc.update("""
				UPDATE organisation_history_cursor SET revision=:revision,active_change_set_id=:active,active_revision=:activeRevision,
				    next_redo_change_set_id=:redo WHERE id=1 AND revision=:expected
				""", new MapSqlParameterSource().addValue("revision", cursor.revision()).addValue("active", cursor.activeChangeSetId())
				.addValue("activeRevision", activeRevision).addValue("redo", cursor.nextRedoChangeSetId()).addValue("expected", expectedRevision)));
	}

	@Transactional
	public void appendRangeReceipt(StoredHistoryRangeReceipt receipt, List<UUID> targets) {
		List<UUID> ordered = List.copyOf(targets);
		if (ordered.isEmpty() || ordered.size() > MAX_RANGE_SIZE || ordered.stream().distinct().count() != ordered.size()) {
			throw new IllegalArgumentException("History range targets must be nonempty, distinct and bounded");
		}
		exactlyOne(jdbc.update("""
				INSERT INTO organisation_history_range_receipt(id,actor_id,idempotency_key,operation,request_fingerprint,expected_revision,created_at)
				VALUES(:id,:actor,:key,:operation,:fingerprint,:revision,:created)
				""", new MapSqlParameterSource().addValue("id", receipt.id()).addValue("actor", receipt.actorId())
				.addValue("key", receipt.idempotencyKey()).addValue("operation", receipt.operation().name())
				.addValue("fingerprint", receipt.requestFingerprint()).addValue("revision", receipt.expectedRevision())
				.addValue("created", Timestamp.from(receipt.createdAt()))));
		for (int index = 0; index < ordered.size(); index++) {
			exactlyOne(jdbc.update("""
					INSERT INTO organisation_history_range_receipt_item(receipt_id,item_index,operation,target_change_set_id,status)
					VALUES(:id,:index,:operation,:target,'UNSTARTED')
					""", Map.of("id", receipt.id(), "index", index, "operation", receipt.operation().name(), "target", ordered.get(index))));
		}
	}

	public Optional<StoredHistoryRangeReceipt> findRangeReceipt(UUID actorId, UUID idempotencyKey) {
		return jdbc.query("SELECT * FROM organisation_history_range_receipt WHERE actor_id=:actor AND idempotency_key=:key",
				Map.of("actor", actorId, "key", idempotencyKey), this::rangeReceipt).stream().findFirst();
	}

	public Optional<StoredHistoryRangeReceipt> findRangeReceiptById(UUID actorId, UUID receiptId) {
		return jdbc.query("SELECT * FROM organisation_history_range_receipt WHERE actor_id=:actor AND id=:id",
				Map.of("actor", actorId, "id", receiptId), this::rangeReceipt).stream().findFirst();
	}

	Optional<StoredHistoryRangeReceipt> findRangeReceiptInternal(UUID receiptId) {
		return jdbc.query("SELECT * FROM organisation_history_range_receipt WHERE id=:id",Map.of("id",receiptId),this::rangeReceipt).stream().findFirst();
	}

	Optional<StoredOrganisationChangeSet> findRangeControl(UUID itemId) {
		return jdbc.query("SELECT * FROM organisation_change_set WHERE range_receipt_item_id=:id",Map.of("id",itemId),this::changeSet).stream().findFirst();
	}

	public List<StoredHistoryRangeItem> findRangeItems(UUID actorId, UUID receiptId) {
		return List.copyOf(jdbc.query("""
				SELECT i.* FROM organisation_history_range_receipt_item i JOIN organisation_history_range_receipt r ON r.id=i.receipt_id
				WHERE r.actor_id=:actor AND r.id=:id ORDER BY i.item_index
				""", Map.of("actor", actorId, "id", receiptId), (rs, row) -> new StoredHistoryRangeItem(uuid(rs, "receipt_id"),
				rs.getInt("item_index"), uuid(rs, "target_change_set_id"), HistoryRangeItemStatus.valueOf(rs.getString("status")),
				uuid(rs, "control_change_set_id"), rs.getObject("resulting_revision", Long.class), rs.getString("failure_code"),uuid(rs,"id"))));
	}

	@Transactional
	public void completeRangeItem(UUID actorId, UUID receiptId, int index, UUID controlChangeSetId, long resultingRevision) {
		Objects.requireNonNull(controlChangeSetId);
		var parameters = itemParameters(actorId, receiptId, index).addValue("control", controlChangeSetId).addValue("revision", resultingRevision);
		exactlyOne(jdbc.update("""
				UPDATE organisation_history_range_receipt_item i SET status='COMPLETED',control_change_set_id=:control,resulting_revision=:revision
				FROM organisation_history_range_receipt r WHERE r.id=i.receipt_id AND r.actor_id=:actor
				AND i.receipt_id=:receipt AND i.item_index=:index AND i.status='UNSTARTED'
				""", parameters));
	}

	@Transactional
	public void failRangeItem(UUID actorId, UUID receiptId, int index, HistoryRangeItemStatus status, String failureCode) {
		if ((status != HistoryRangeItemStatus.FAILED && status != HistoryRangeItemStatus.STALE)
				|| failureCode == null || !failureCode.matches("[A-Z][A-Z0-9_]{0,63}")) {
			throw new IllegalArgumentException("A failed range item requires a bounded failure code");
		}
		exactlyOne(jdbc.update("""
				UPDATE organisation_history_range_receipt_item i SET status=:status,failure_code=:code
				FROM organisation_history_range_receipt r WHERE r.id=i.receipt_id AND r.actor_id=:actor
				AND i.receipt_id=:receipt AND i.item_index=:index AND i.status='UNSTARTED'
				""", itemParameters(actorId, receiptId, index).addValue("status", status.name()).addValue("code", failureCode)));
	}

	private StoredOrganisationChangeSet changeSet(ResultSet rs, int row) throws SQLException {
		return new StoredOrganisationChangeSet(uuid(rs, "id"), rs.getLong("revision"), rs.getTimestamp("committed_at").toInstant(),
				uuid(rs, "actor_id"), rs.getString("actor_display_name"), OrganisationChangeKind.valueOf(rs.getString("kind")),
				OrganisationChangeSource.valueOf(rs.getString("source")), uuid(rs, "command_id"), uuid(rs, "import_preview_id"),
				uuid(rs, "receipt_id"), uuid(rs, "parent_change_set_id"), uuid(rs, "undoes_change_set_id"), uuid(rs, "redoes_change_set_id"),
				json.readValue(rs.getString("summary_arguments"), new TypeReference<Map<String, String>>() { }));
	}

	private StoredHistoryRangeReceipt rangeReceipt(ResultSet rs, int row) throws SQLException {
		return new StoredHistoryRangeReceipt(uuid(rs, "id"), uuid(rs, "actor_id"), uuid(rs, "idempotency_key"),
				OrganisationChangeKind.valueOf(rs.getString("operation")), rs.getString("request_fingerprint"),
				rs.getLong("expected_revision"), rs.getTimestamp("created_at").toInstant());
	}

	private StoredOrganisationChangeSet requiredChangeSet(UUID id) {
		return findChangeSet(id).orElseThrow(() -> new IllegalArgumentException("Referenced history change set does not exist"));
	}

	private void validateObject(String payload, int limit) {
		Objects.requireNonNull(payload);
		if (payload.length() > limit || payload.getBytes(StandardCharsets.UTF_8).length > limit) {
			throw new IllegalArgumentException("History JSON exceeds its storage limit");
		}
		if (!json.readTree(payload).isObject()) throw new IllegalArgumentException("History payload must be a JSON object");
	}

	private static MapSqlParameterSource itemParameters(UUID actor, UUID receipt, int index) {
		if (index < 0 || index >= MAX_RANGE_SIZE) throw new IllegalArgumentException("Invalid range item index");
		return new MapSqlParameterSource().addValue("actor", Objects.requireNonNull(actor))
				.addValue("receipt", Objects.requireNonNull(receipt)).addValue("index", index);
	}

	private static UUID uuid(ResultSet rs, String column) throws SQLException { return rs.getObject(column, UUID.class); }
	private static void exactlyOne(int affected) {
		if (affected != 1) throw new IllegalStateException("Expected one history row, affected " + affected);
	}
	private static String sha256(byte[] bytes) {
		try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
		catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("SHA-256 is unavailable", exception); }
	}
}

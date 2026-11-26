package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.userimport.UserImportIssueCode.MISSING_MAPPING;
import static com.jm.simpleorgchart.userimport.UserImportIssuePhase.MAPPING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.Entity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

class UserImportPreviewServiceTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);
	private static final UserImportPreviewSettings SETTINGS = new UserImportPreviewSettings(
			FirstRow.HEADER,
			new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, null),
			ExistingEmailStrategy.ERROR);
	private static final ParsedImportSource SOURCE = new ParsedImportSource(
			FirstRow.HEADER, List.of("Name", "Email", "Job"), 3,
			List.of(new CsvImportRow(2, List.of("Ada", "ada@example.com", "Engineer"))));
	private static final UserImportSnapshot SNAPSHOT = new UserImportSnapshot(List.of(), List.of(), List.of(), List.of());
	private static final UserImportIssue MAPPING_ISSUE = new UserImportIssue(
			MISSING_MAPPING, MAPPING, null, UserImportField.FULL_NAME, null, MISSING_MAPPING.message());
	private static final UserImportPreviewEvaluation REJECTED_EVALUATION = new UserImportPreviewEvaluation(
			List.of(), List.of(MAPPING_ISSUE), List.of(), List.of(),
			0, Optional.empty());

	@Test
	void structuralRejectionSkipsSnapshotReadingAndStoresNoSourceOrRevision() {
		UserImportIssue fileIssue = new UserImportIssue(UserImportIssueCode.EMPTY_FILE,
				UserImportIssuePhase.FILE, null, null, null, UserImportIssueCode.EMPTY_FILE.message());
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 8);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		UserImportPreviewService service = service(session, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Rejected(List.of(fileIssue)), evaluator);

		UserImportPreviewView result = service.create(ACTOR, new byte[] {1, 2, 3}, SETTINGS);

		assertThat(snapshots.readCount).isZero();
		assertThat(snapshots.currentRevisionCount).isZero();
		assertThat(evaluator.count).isZero();
		assertThat(result.preview().source()).isNull();
		assertThat(result.preview().capturedOrganisationRevision()).isNull();
		assertThat(result.currentOrganisationRevision()).isNull();
		assertThat(result.preview().issues()).containsExactly(fileIssue);
		assertThat(result.preview().rows()).isEmpty();
		assertThat(result.revalidatable()).isFalse();
		assertThat(session.current(ACTOR)).containsSame(result.preview());
	}

	@Test
	void parsedMappingRejectionStoresTheSourceAndCapturedSnapshotRevision() {
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 9);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		UserImportPreviewService service = service(session, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE), evaluator);

		UserImportPreviewView result = service.create(ACTOR, new byte[] {1}, SETTINGS);

		assertThat(snapshots.readCount).isOne();
		assertThat(snapshots.currentRevisionCount).isOne();
		assertThat(evaluator.count).isOne();
		assertThat(evaluator.source).isSameAs(SOURCE);
		assertThat(evaluator.snapshot).isSameAs(SNAPSHOT);
		assertThat(result.preview().source()).isSameAs(SOURCE);
		assertThat(result.preview().capturedOrganisationRevision()).isEqualTo(8);
		assertThat(result.currentOrganisationRevision()).isEqualTo(9);
		assertThat(result.preview().issues()).containsExactly(MAPPING_ISSUE);
		assertThat(result.preview().parsedRowCount()).isOne();
		assertThat(result.valid()).isFalse();
		assertThat(result.stale()).isTrue();
		assertThat(result.revalidatable()).isTrue();
	}

	@Test
	void failedEvaluationLeavesTheExistingPreviewCurrent() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview existing = structuralPreview(id(11), ACTOR);
		session.replace(existing);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 8);
		RuntimeException failure = new RuntimeException("evaluation failed");
		UserImportPreviewService service = service(session, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE),
				(source, mappings, strategy, actorId, snapshot) -> {
					assertThat(session.current(ACTOR)).containsSame(existing);
					throw failure;
				});

		assertThatThrownBy(() -> service.create(ACTOR, new byte[] {1}, SETTINGS)).isSameAs(failure);
		assertThat(session.current(ACTOR)).containsSame(existing);
		assertThat(snapshots.currentRevisionCount).isZero();
	}

	@Test
	void getReadsCurrentRevisionWithoutReevaluatingTheStoredPreview() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview stored = parsedPreview(id(11), ACTOR, 8, SOURCE, SETTINGS, REJECTED_EVALUATION);
		session.replace(stored);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 9);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportPreviewService service = service(session, snapshots,
				(bytes, firstRow) -> { throw new AssertionError("get must not parse"); }, evaluator);

		UserImportPreviewView result = service.get(ACTOR, stored.id());

		assertThat(result.preview()).isSameAs(stored);
		assertThat(result.currentOrganisationRevision()).isEqualTo(9);
		assertThat(result.stale()).isTrue();
		assertThat(snapshots.readCount).isZero();
		assertThat(snapshots.currentRevisionCount).isOne();
		assertThat(evaluator.count).isZero();
		assertThatThrownBy(() -> service.get(ACTOR, id(999)))
				.isInstanceOf(UserImportPreviewNotFoundException.class)
				.hasMessage("User import preview was not found");
		assertThatThrownBy(() -> service.get(OTHER_ACTOR, stored.id()))
				.isInstanceOf(UserImportPreviewNotFoundException.class)
				.hasMessage("User import preview was not found");
	}

	@Test
	void getTreatsACurrentDraftAsAMissingPreview() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft draft = new StoredUserImportDraft(
				id(11), ACTOR, SOURCE, UserImportDraftSettings.blank(), 0);
		session.replace(draft);
		UserImportPreviewService service = service(
				session,
				new FakeSnapshotReader(8, 8),
				(bytes, firstRow) -> { throw new AssertionError("get must not parse"); },
				(source, mappings, strategy, actorId, snapshot) -> {
					throw new AssertionError("get must not evaluate");
				});

		assertThatThrownBy(() -> service.get(ACTOR, draft.id()))
				.isInstanceOf(UserImportPreviewNotFoundException.class)
				.hasMessage("User import preview was not found");
	}

	@Test
	void revalidationReusesTheExactSourceAndSettingsAndCreatesAUuidV7Replacement() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview original = parsedPreview(id(11), ACTOR, 8, SOURCE, SETTINGS, REJECTED_EVALUATION);
		session.replace(original);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(10, 10);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportPreviewService service = service(session, snapshots,
				(bytes, firstRow) -> { throw new AssertionError("revalidation must not parse bytes"); }, evaluator);

		UserImportPreviewView result = service.revalidate(ACTOR, original.id());

		assertThat(evaluator.source).isSameAs(SOURCE);
		assertThat(evaluator.mappings).isSameAs(SETTINGS.mappings());
		assertThat(evaluator.strategy).isSameAs(SETTINGS.existingEmailStrategy());
		assertThat(evaluator.actorId).isEqualTo(ACTOR);
		assertThat(evaluator.snapshot).isSameAs(SNAPSHOT);
		assertThat(result.preview().id()).isNotEqualTo(original.id());
		assertThat(result.preview().id().version()).isEqualTo(7);
		assertThat(result.preview().source()).isSameAs(original.source());
		assertThat(result.preview().settings()).isSameAs(original.settings());
		assertThat(result.preview().capturedOrganisationRevision()).isEqualTo(10);
		assertThat(session.current(ACTOR)).containsSame(result.preview());
	}

	@Test
	void revalidationRejectsMissingUnparsedAndChangedPreviewsWithoutReplacingANewerValue() {
		FakeSnapshotReader snapshots = new FakeSnapshotReader(10, 10);
		UserImportWorkflowSession emptySession = new UserImportWorkflowSession();
		UserImportPreviewService emptyService = service(emptySession, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE),
				(source, mappings, strategy, actorId, snapshot) -> REJECTED_EVALUATION);
		assertThatThrownBy(() -> emptyService.revalidate(ACTOR, id(11)))
				.isInstanceOf(UserImportPreviewNotFoundException.class)
				.hasMessage("User import preview was not found");

		UserImportWorkflowSession structuralSession = new UserImportWorkflowSession();
		StoredUserImportPreview structural = structuralPreview(id(12), ACTOR);
		structuralSession.replace(structural);
		UserImportPreviewService structuralService = service(structuralSession, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE),
				(source, mappings, strategy, actorId, snapshot) -> REJECTED_EVALUATION);
		assertThatThrownBy(() -> structuralService.revalidate(ACTOR, structural.id()))
				.isInstanceOf(UserImportPreviewNotRevalidatableException.class)
				.hasMessage("User import preview cannot be revalidated; upload the file again");
		assertThat(structuralSession.current(ACTOR)).containsSame(structural);

		UserImportWorkflowSession racingSession = new UserImportWorkflowSession();
		StoredUserImportPreview original = parsedPreview(id(13), ACTOR, 8, SOURCE, SETTINGS, REJECTED_EVALUATION);
		StoredUserImportPreview newer = parsedPreview(id(14), ACTOR, 9, SOURCE, SETTINGS, REJECTED_EVALUATION);
		racingSession.replace(original);
		UserImportPreviewService racingService = service(racingSession, snapshots,
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE),
				(source, mappings, strategy, actorId, snapshot) -> {
					racingSession.replace(newer);
					return REJECTED_EVALUATION;
				});
		assertThatThrownBy(() -> racingService.revalidate(ACTOR, original.id()))
				.isInstanceOf(UserImportPreviewChangedException.class)
				.hasMessage("User import preview changed during revalidation");
		assertThat(racingSession.current(ACTOR)).containsSame(newer);
	}

	@Test
	void storedPreviewComponentsContainNoRawBytesServletMultipartOrJpaEntityTypes() {
		List<Class<?>> forbiddenTypes = List.of(byte[].class, MultipartFile.class,
				HttpServletRequest.class, HttpSession.class);

		assertThat(StoredUserImportPreview.class.getRecordComponents())
				.extracting(RecordComponent::getType)
				.allSatisfy(componentType -> {
					assertThat(forbiddenTypes).noneMatch(type -> type.isAssignableFrom(componentType));
					assertThat(componentType.isAnnotationPresent(Entity.class)).isFalse();
				});
		assertThat(StoredUserImportPreview.class.getDeclaredFields())
				.extracting(java.lang.reflect.Field::getType)
				.allSatisfy(fieldType -> {
					assertThat(forbiddenTypes).noneMatch(type -> type.isAssignableFrom(fieldType));
					assertThat(fieldType.isAnnotationPresent(Entity.class)).isFalse();
				});
	}

	private static UserImportPreviewService service(
			UserImportWorkflowSession session,
			FakeSnapshotReader snapshots,
			UserImportPreviewService.Parser parser,
			UserImportPreviewService.Evaluator evaluator) {
		return new UserImportPreviewService(session, snapshots, parser, evaluator);
	}

	private static StoredUserImportPreview structuralPreview(UUID id, UUID actorId) {
		return new StoredUserImportPreview(id, actorId, SETTINGS, null, null,
				List.of(), List.of(), List.of(), List.of(),
				0, Optional.empty());
	}

	private static StoredUserImportPreview parsedPreview(
			UUID id,
			UUID actorId,
			long revision,
			ParsedImportSource source,
			UserImportPreviewSettings settings,
			UserImportPreviewEvaluation evaluation) {
		return new StoredUserImportPreview(id, actorId, settings, source, revision,
				evaluation.rows(), evaluation.issues(), evaluation.newTeams(), evaluation.newJobRoles(),
				evaluation.proposedAdministratorCount(), evaluation.proposal());
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}

	private static final class FakeSnapshotReader extends UserImportSnapshotReader {

		private final long snapshotRevision;
		private final long currentRevision;
		private int readCount;
		private int currentRevisionCount;

		private FakeSnapshotReader(long snapshotRevision, long currentRevision) {
			super(null, null, null, null, null);
			this.snapshotRevision = snapshotRevision;
			this.currentRevision = currentRevision;
		}

		@Override
		public RevisionedUserImportSnapshot read() {
			readCount++;
			return new RevisionedUserImportSnapshot(snapshotRevision, SNAPSHOT);
		}

		@Override
		public long currentRevision() {
			currentRevisionCount++;
			return currentRevision;
		}
	}

	private static final class RecordingEvaluator implements UserImportPreviewService.Evaluator {

		private final UserImportPreviewEvaluation result;
		private int count;
		private ParsedImportSource source;
		private UserImportMappings mappings;
		private ExistingEmailStrategy strategy;
		private UUID actorId;
		private UserImportSnapshot snapshot;

		private RecordingEvaluator(UserImportPreviewEvaluation result) {
			this.result = result;
		}

		@Override
		public UserImportPreviewEvaluation evaluate(
				ParsedImportSource source,
				UserImportMappings mappings,
				ExistingEmailStrategy strategy,
				UUID actorId,
				UserImportSnapshot snapshot) {
			count++;
			this.source = source;
			this.mappings = mappings;
			this.strategy = strategy;
			this.actorId = actorId;
			this.snapshot = snapshot;
			return result;
		}
	}
}

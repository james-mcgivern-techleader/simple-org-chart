package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class UserImportDraftPreviewServiceTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);
	private static final ParsedImportSource SOURCE = new ParsedImportSource(
			FirstRow.HEADER,
			List.of("Name", "Email", "Job", "Admin"),
			4,
			List.of(new CsvImportRow(2, List.of("Ada", "ada@example.com", "Engineer", "true"))));
	private static final UserImportMappings COLUMN_MAPPINGS = new UserImportMappings(
			"{Name}", "{Email}", "{Job}", null, null, null, "Admin", null);
	private static final UserImportDraftSettings SETTINGS = new UserImportDraftSettings(
			COLUMN_MAPPINGS, ExistingEmailStrategy.ERROR);
	private static final UserImportSnapshot SNAPSHOT = new UserImportSnapshot(List.of(), List.of(), List.of(), List.of());

	@ParameterizedTest
	@MethodSource("previewEvaluations")
	void compilableMappingsCreateImmutablePreviewsForValidRowInvalidAndGlobalInvalidResults(
			UserImportPreviewEvaluation evaluation) {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft draft = draft(id(10), SETTINGS, 4);
		session.replace(draft);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(17, 18);
		RecordingEvaluator evaluator = new RecordingEvaluator(evaluation);
		UserImportDraftPreviewService service = service(session, snapshots, evaluator);

		UserImportDraftPreviewResult result = service.generate(
				ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 4));

		assertThat(result).isInstanceOfSatisfying(UserImportDraftPreviewResult.Created.class, created -> {
			StoredUserImportPreview preview = created.preview().preview();
			assertThat(preview.id()).isNotEqualTo(draft.id());
			assertThat(preview.id().version()).isEqualTo(7);
			assertThat(preview.actorId()).isEqualTo(ACTOR);
			assertThat(preview.source()).isSameAs(SOURCE);
			assertThat(preview.settings()).isEqualTo(new UserImportPreviewSettings(
					FirstRow.HEADER, COLUMN_MAPPINGS, ExistingEmailStrategy.ERROR));
			assertThat(preview.capturedOrganisationRevision()).isEqualTo(17);
			assertThat(preview.rows()).isEqualTo(evaluation.rows());
			assertThat(preview.issues()).isEqualTo(evaluation.issues());
			assertThat(preview.proposal()).isEqualTo(evaluation.proposal());
			assertThat(created.preview().currentOrganisationRevision()).isEqualTo(18);
			assertThat(session.current(ACTOR)).containsSame(preview);
		});
		assertThat(snapshots.readCount).isOne();
		assertThat(snapshots.currentRevisionCount).isOne();
		assertThat(evaluator.count).isOne();
	}

	@Test
	void fixedAdministratorMappingIsPassedUnchangedToEvaluation() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		UserImportMappings mappings = new UserImportMappings(
				"{Name}", "{Email}", "{Job}", null, null, null, null, false);
		StoredUserImportDraft draft = draft(id(11),
				new UserImportDraftSettings(mappings, ExistingEmailStrategy.SKIP), 0);
		session.replace(draft);
		RecordingEvaluator evaluator = new RecordingEvaluator(validEvaluation());

		service(session, new FakeSnapshotReader(21, 21), evaluator)
				.generate(ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 0));

		assertThat(evaluator.mappings).isSameAs(mappings);
		assertThat(evaluator.mappings.isAdminColumn()).isNull();
		assertThat(evaluator.mappings.fixedIsAdmin()).isFalse();
	}

	@Test
	void incompleteOrMalformedMappingsReturnFreshDiagnosticsWithoutReadingASnapshotOrChangingTheDraft() {
		for (UserImportMappings mappings : List.of(
				new UserImportMappings(null, null, null, null, null, null, null, null),
				new UserImportMappings("{Missing}", "{Email}", "{Job}", null, null, null, "Admin", null))) {
			UserImportWorkflowSession session = new UserImportWorkflowSession();
			StoredUserImportDraft draft = draft(id(12),
					new UserImportDraftSettings(mappings, ExistingEmailStrategy.ERROR), 9);
			session.replace(draft);
			FakeSnapshotReader snapshots = new FakeSnapshotReader(30, 30);
			RecordingEvaluator evaluator = new RecordingEvaluator(validEvaluation());

			UserImportDraftPreviewResult result = service(session, snapshots, evaluator).generate(
					ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 9));

			assertThat(result).isInstanceOfSatisfying(UserImportDraftPreviewResult.MappingRejected.class, rejected -> {
				assertThat(rejected.draft().draft()).isSameAs(draft);
				assertThat(rejected.draft().draft().version()).isEqualTo(9);
				assertThat(rejected.draft().mappingPreview().issues()).isNotEmpty()
						.allSatisfy(issue -> assertThat(issue.phase()).isEqualTo(UserImportIssuePhase.MAPPING));
			});
			assertThat(session.current(ACTOR)).containsSame(draft);
			assertThat(snapshots.readCount).isZero();
			assertThat(snapshots.currentRevisionCount).isZero();
			assertThat(evaluator.count).isZero();
		}
	}

	@Test
	void staleOrMismatchedEtagsFailBeforeEvaluationAndRetainTheExactDraft() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft draft = draft(id(13), SETTINGS, 3);
		session.replace(draft);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(40, 40);
		RecordingEvaluator evaluator = new RecordingEvaluator(validEvaluation());
		UserImportDraftPreviewService service = service(session, snapshots, evaluator);

		assertThatThrownBy(() -> service.generate(
				ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 2)))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThatThrownBy(() -> service.generate(
				ACTOR, draft.id(), new UserImportDraftEtag(id(999), 3)))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(session.current(ACTOR)).containsSame(draft);
		assertThat(snapshots.readCount).isZero();
		assertThat(evaluator.count).isZero();
	}

	@Test
	void foreignActorAndNonCurrentIdsUseTheNonDisclosingDraftNotFoundFailure() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft draft = draft(id(14), SETTINGS, 0);
		session.replace(draft);
		UserImportDraftPreviewService service = service(
				session, new FakeSnapshotReader(1, 1), new RecordingEvaluator(validEvaluation()));

		assertThatThrownBy(() -> service.generate(
				OTHER_ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 0)))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThatThrownBy(() -> service.generate(
				ACTOR, id(999), new UserImportDraftEtag(id(999), 0)))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class)
				.hasMessage("User import draft was not found");
		assertThat(session.current(ACTOR)).containsSame(draft);
	}

	@Test
	void concurrentReplacementWinsAndTurnsTheCompletedEvaluationIntoADraftChangedFailure() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft original = draft(id(15), SETTINGS, 0);
		StoredUserImportDraft winner = draft(original.id(), SETTINGS, 1);
		session.replace(original);
		RecordingEvaluator evaluator = new RecordingEvaluator(validEvaluation()) {
			@Override
			public UserImportPreviewEvaluation evaluate(
					ParsedImportSource source,
					UserImportMappings mappings,
					ExistingEmailStrategy strategy,
					UUID actorId,
					UserImportSnapshot snapshot) {
				session.replace(winner);
				return super.evaluate(source, mappings, strategy, actorId, snapshot);
			}
		};

		assertThatThrownBy(() -> service(session, new FakeSnapshotReader(50, 50), evaluator).generate(
				ACTOR, original.id(), new UserImportDraftEtag(original.id(), 0)))
				.isInstanceOfSatisfying(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(
								com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PRECONDITION_FAILED));
		assertThat(session.current(ACTOR)).containsSame(winner);
	}

	@Test
	void successfulGenerationMakesTheOldDraftIdImmediatelyNonCurrent() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportDraft draft = draft(id(17), SETTINGS, 0);
		session.replace(draft);
		UserImportDraftPreviewService service = service(
				session, new FakeSnapshotReader(60, 60), new RecordingEvaluator(validEvaluation()));

		service.generate(ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 0));

		assertThatThrownBy(() -> service.generate(
				ACTOR, draft.id(), new UserImportDraftEtag(draft.id(), 0)))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
	}

	private static List<UserImportPreviewEvaluation> previewEvaluations() {
		UserImportRowResult invalidRow = new UserImportRowResult(
				2, UserImportRowAction.INVALID, null,
				new UserImportRowValues("Ada", "bad", null, null, "Engineer", null, true),
				List.of(), List.of(UserImportIssueCode.INVALID_EMAIL));
		return List.of(
				validEvaluation(),
				new UserImportPreviewEvaluation(
						List.of(invalidRow),
						List.of(issue(UserImportIssueCode.INVALID_EMAIL, UserImportIssuePhase.ROW, 2L,
								UserImportField.EMAIL)),
						List.of(), List.of(), 0, Optional.empty()),
				new UserImportPreviewEvaluation(
						List.of(),
						List.of(issue(UserImportIssueCode.ADMINISTRATOR_REQUIRED,
								UserImportIssuePhase.PROPOSED_STATE, null, null)),
						List.of(), List.of(), 0, Optional.empty()));
	}

	private static UserImportPreviewEvaluation validEvaluation() {
		return new UserImportPreviewEvaluation(
				List.of(), List.of(), List.of(), List.of(),
				0,
				Optional.of(new UserImportProposal(
						new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of())));
	}

	private static UserImportIssue issue(
			UserImportIssueCode code,
			UserImportIssuePhase phase,
			Long recordNumber,
			UserImportField field) {
		return new UserImportIssue(code, phase, recordNumber, field, null, code.message());
	}

	private static StoredUserImportDraft draft(UUID id, UserImportDraftSettings settings, long version) {
		return new StoredUserImportDraft(id, ACTOR, SOURCE, settings, version);
	}

	private static UserImportDraftPreviewService service(
			UserImportWorkflowSession session,
			FakeSnapshotReader snapshots,
			UserImportPreviewService.Evaluator evaluator) {
		UserImportPreviewService previewService = new UserImportPreviewService(
				session,
				snapshots,
				evaluator);
		return new UserImportDraftPreviewService(
				session, new UserImportDraftMappingPreviewer(), previewService);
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

	private static class RecordingEvaluator implements UserImportPreviewService.Evaluator {

		private final UserImportPreviewEvaluation result;
		private int count;
		private UserImportMappings mappings;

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
			this.mappings = mappings;
			assertThat(source).isSameAs(SOURCE);
			assertThat(actorId).isEqualTo(ACTOR);
			assertThat(snapshot).isSameAs(SNAPSHOT);
			return result;
		}
	}
}

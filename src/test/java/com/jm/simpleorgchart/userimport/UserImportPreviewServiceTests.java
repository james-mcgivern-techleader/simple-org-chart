package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.userimport.UserImportIssueCode.MISSING_MAPPING;
import static com.jm.simpleorgchart.userimport.UserImportIssuePhase.MAPPING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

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
			List.of(), List.of(MAPPING_ISSUE), List.of(), List.of(), 0, Optional.empty());

	@Test
	void everyStoredPreviewRequiresParsedSourceAndANonNegativePrimitiveRevision() {
		assertThatNullPointerException().isThrownBy(() -> new StoredUserImportPreview(
				id(11), ACTOR, SETTINGS, null, 0,
				List.of(), List.of(), List.of(), List.of(), 0, Optional.empty()));
		assertThatThrownBy(() -> preview(id(11), ACTOR, -1, false))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Captured organisation revision must not be negative");
		assertThat(StoredUserImportPreview.class.getRecordComponents())
				.filteredOn(component -> component.getName().equals("capturedOrganisationRevision"))
				.extracting(RecordComponent::getType)
				.containsExactly(long.class);
	}

	@Test
	void evaluateStoresTheExactSourceAndCapturedSnapshotRevision() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 9);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportPreviewService service = new UserImportPreviewService(session, snapshots, evaluator);

		UserImportPreviewView result = service.evaluate(ACTOR, SOURCE, SETTINGS);

		assertThat(evaluator.source).isSameAs(SOURCE);
		assertThat(evaluator.snapshot).isSameAs(SNAPSHOT);
		assertThat(result.preview().source()).isSameAs(SOURCE);
		assertThat(result.preview().capturedOrganisationRevision()).isEqualTo(8);
		assertThat(result.currentOrganisationRevision()).isEqualTo(9);
		assertThat(result.preview().issues()).containsExactly(MAPPING_ISSUE);
		assertThat(result.preview().parsedRowCount()).isOne();
	}

	@Test
	void getReadsCurrentRevisionWithoutReevaluatingTheStoredPreview() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview stored = preview(id(11), ACTOR, 8, false);
		session.replace(stored);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(8, 9);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportPreviewService service = new UserImportPreviewService(session, snapshots, evaluator);

		UserImportPreviewView result = service.get(ACTOR, stored.id());

		assertThat(result.preview()).isSameAs(stored);
		assertThat(result.currentOrganisationRevision()).isEqualTo(9);
		assertThat(result.stale()).isTrue();
		assertThat(snapshots.readCount).isZero();
		assertThat(snapshots.currentRevisionCount).isOne();
		assertThat(evaluator.count).isZero();
		assertThatThrownBy(() -> service.get(OTHER_ACTOR, stored.id()))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
	}

	@Test
	void revalidationAlwaysReusesParsedInputAndRejectsConfirmedPreviews() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview original = preview(id(11), ACTOR, 8, false);
		session.replace(original);
		FakeSnapshotReader snapshots = new FakeSnapshotReader(10, 10);
		RecordingEvaluator evaluator = new RecordingEvaluator(REJECTED_EVALUATION);
		UserImportPreviewService service = new UserImportPreviewService(session, snapshots, evaluator);

		UserImportPreviewView result = service.revalidate(ACTOR, original.id(),
				StrongEtag.parse(UserImportPreviewEtag.from(new UserImportPreviewView(original, 10))));

		assertThat(evaluator.source).isSameAs(SOURCE);
		assertThat(result.preview().source()).isSameAs(SOURCE);
		assertThat(result.preview().capturedOrganisationRevision()).isEqualTo(10);
		assertThat(session.current(ACTOR)).containsSame(result.preview());

		StoredUserImportPreview confirmed = result.preview().withConfirmed();
		session.replace(confirmed);
		assertThatThrownBy(() -> service.revalidate(ACTOR, confirmed.id(),
				StrongEtag.parse(UserImportPreviewEtag.from(new UserImportPreviewView(confirmed, 10)))))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(session.current(ACTOR)).containsSame(confirmed);
	}

	@Test
	void revalidationCannotReplaceANewerWorkflow() {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		StoredUserImportPreview original = preview(id(11), ACTOR, 8, false);
		StoredUserImportPreview newer = preview(id(12), ACTOR, 9, false);
		session.replace(original);
		UserImportPreviewService service = new UserImportPreviewService(
				session,
				new FakeSnapshotReader(10, 10),
				(source, mappings, strategy, actorId, snapshot) -> {
					session.replace(newer);
					return REJECTED_EVALUATION;
				});

		assertThatThrownBy(() -> service.revalidate(ACTOR, original.id(),
				StrongEtag.parse(UserImportPreviewEtag.from(new UserImportPreviewView(original, 10)))))
				.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		assertThat(session.current(ACTOR)).containsSame(newer);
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
	}

	private static StoredUserImportPreview preview(UUID id, UUID actorId, long revision, boolean confirmed) {
		return new StoredUserImportPreview(id, actorId, SETTINGS, SOURCE, revision,
				REJECTED_EVALUATION.rows(), REJECTED_EVALUATION.issues(),
				REJECTED_EVALUATION.newTeams(), REJECTED_EVALUATION.newJobRoles(),
				REJECTED_EVALUATION.proposedAdministratorCount(), REJECTED_EVALUATION.proposal(), confirmed);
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
			this.snapshot = snapshot;
			return result;
		}
	}
}

package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class UserImportPreviewConcurrencyTests {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);
	private static final UUID ACTOR = new UUID(0, 1);
	private static final UserImportPreviewSettings SETTINGS = new UserImportPreviewSettings(
			FirstRow.HEADER,
			new UserImportMappings("{Name}", "{Email}", "{Role}", null, null, null, "Admin"),
			ExistingEmailStrategy.ERROR);
	private static final ParsedImportSource SOURCE = new ParsedImportSource(
			FirstRow.HEADER,
			List.of("Name", "Email", "Role", "Admin"),
			4,
			List.of(new CsvImportRow(2, List.of("Ada", "ada@example.com", "Engineer", "false"))));
	private static final UserImportSnapshot SNAPSHOT = new UserImportSnapshot(List.of(), List.of(), List.of());
	private static final UserImportPreviewEvaluation EVALUATION = new UserImportPreviewEvaluation(
			List.of(),
			List.of(new UserImportIssue(UserImportIssueCode.MISSING_MAPPING, UserImportIssuePhase.MAPPING,
					null, UserImportField.FULL_NAME, null, UserImportIssueCode.MISSING_MAPPING.message())),
			List.of(),
			List.of(),
			0,
			Optional.empty());

	@Test
	void revalidationCannotReplaceANewerPreviewCreatedWhileEvaluationIsInFlight() throws Exception {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		CountDownLatch revalidationEvaluating = new CountDownLatch(1);
		CountDownLatch releaseRevalidation = new CountDownLatch(1);
		AtomicInteger evaluations = new AtomicInteger();
		UserImportPreviewService service = new UserImportPreviewService(
				session,
				new FixedSnapshotReader(),
				(bytes, firstRow) -> new CsvParsingResult.Parsed(SOURCE),
				(source, mappings, strategy, actorId, snapshot) -> {
					int evaluation = evaluations.incrementAndGet();
					if (evaluation == 2) {
						revalidationEvaluating.countDown();
						await(releaseRevalidation, "release revalidation evaluation");
					}
					return EVALUATION;
				});
		UserImportPreviewView previewA = service.create(ACTOR, new byte[] {1}, SETTINGS);

		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<UserImportPreviewView> revalidation = executor.submit(
					() -> service.revalidate(ACTOR, previewA.preview().id()));
			assertThat(revalidationEvaluating.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			UserImportPreviewView previewB = service.create(ACTOR, new byte[] {2}, SETTINGS);
			releaseRevalidation.countDown();

			assertThatThrownBy(() -> revalidation.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(UserImportPreviewChangedException.class);
			assertThat(service.get(ACTOR, previewB.preview().id()).preview()).isSameAs(previewB.preview());
			assertThatThrownBy(() -> service.get(ACTOR, previewA.preview().id()))
					.isInstanceOf(UserImportPreviewNotFoundException.class);
		}
		finally {
			releaseRevalidation.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	@Test
	void previewToDraftCannotOverwriteConcurrentRevalidationOrNewUpload() throws Exception {
		for (boolean replacementIsPreview : List.of(true, false)) {
			ControlledWorkflowSession session = new ControlledWorkflowSession();
			StoredUserImportPreview original = preview(new UUID(0, 11));
			session.replace(original);
			UserImportPreviewDraftService service = new UserImportPreviewDraftService(
					session, new FixedSnapshotReader(), new UserImportDraftMappingPreviewer());
			String etag = UserImportPreviewEtag.from(new UserImportPreviewView(original, 7L));

			try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
				Future<UserImportDraftView> transition = executor.submit(() -> service.resume(
						ACTOR, original.id(), UserImportStrongEtag.parse(etag)));
				assertThat(session.transitionReady.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
				StoredUserImportWorkflow winner = replacementIsPreview
						? preview(new UUID(0, 12))
						: new StoredUserImportDraft(
								new UUID(0, 13), ACTOR, SOURCE,
								new UserImportDraftSettings(SETTINGS.mappings(), ExistingEmailStrategy.ERROR), 0);
				session.replace(winner);
				session.releaseTransition.countDown();

				assertThatThrownBy(() -> transition.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
						.hasRootCauseInstanceOf(UserImportPreviewChangedException.class);
				assertThat(session.current(ACTOR)).containsSame(winner);
			}
			finally {
				session.releaseTransition.countDown();
			}
		}
	}

	@Test
	void previewToDraftCannotOverwriteConcurrentConfirmationOfTheSamePreviewId() throws Exception {
		ControlledWorkflowSession session = new ControlledWorkflowSession();
		StoredUserImportPreview original = preview(new UUID(0, 21));
		session.replace(original);
		UserImportPreviewDraftService service = new UserImportPreviewDraftService(
				session, new FixedSnapshotReader(), new UserImportDraftMappingPreviewer());
		String etag = UserImportPreviewEtag.from(new UserImportPreviewView(original, 7L));

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<UserImportDraftView> transition = executor.submit(() -> service.resume(
					ACTOR, original.id(), UserImportStrongEtag.parse(etag)));
			assertThat(session.transitionReady.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			assertThat(session.confirmIfCurrent(ACTOR, original.id())).isTrue();
			session.releaseTransition.countDown();

			assertThatThrownBy(() -> transition.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(UserImportPreviewChangedException.class);
			assertThat(((StoredUserImportPreview) session.current(ACTOR).orElseThrow()).confirmed()).isTrue();
		}
		finally {
			session.releaseTransition.countDown();
		}
	}

	private static void await(CountDownLatch latch, String description) {
		try {
			if (!latch.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new IllegalStateException("Timed out waiting to " + description);
			}
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting to " + description, exception);
		}
	}

	private static StoredUserImportPreview preview(UUID id) {
		return new StoredUserImportPreview(
				id, ACTOR, SETTINGS, SOURCE, 7L,
				List.of(), List.of(), List.of(), List.of(), 0, Optional.empty());
	}

	private static final class ControlledWorkflowSession extends UserImportWorkflowSession {

		private final CountDownLatch transitionReady = new CountDownLatch(1);
		private final CountDownLatch releaseTransition = new CountDownLatch(1);

		@Override
		public boolean replacePreviewIfCurrent(
				UUID actorId,
				StoredUserImportPreview expected,
				StoredUserImportWorkflow replacement) {
			transitionReady.countDown();
			await(releaseTransition, "release preview-to-draft transition");
			return super.replacePreviewIfCurrent(actorId, expected, replacement);
		}
	}

	private static final class FixedSnapshotReader extends UserImportSnapshotReader {

		private FixedSnapshotReader() {
			super(null, null, null, null);
		}

		@Override
		public RevisionedUserImportSnapshot read() {
			return new RevisionedUserImportSnapshot(7, SNAPSHOT);
		}

		@Override
		public long currentRevision() {
			return 7;
		}
	}
}

package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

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
	private static final UserImportSnapshot SNAPSHOT = new UserImportSnapshot(List.of(), List.of(), List.of(), List.of());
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
		UserImportPreviewService service = new UserImportPreviewService(
				session,
				new FixedSnapshotReader(),
				(source, mappings, strategy, actorId, snapshot) -> {
					revalidationEvaluating.countDown();
					await(releaseRevalidation, "release revalidation evaluation");
					return EVALUATION;
				});
		StoredUserImportPreview storedA = preview(new UUID(0, 1));
		session.replace(storedA);
		UserImportPreviewView previewA = new UserImportPreviewView(storedA, 7);

		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<UserImportPreviewView> revalidation = executor.submit(
					() -> service.revalidate(ACTOR, previewA.preview().id(),
							StrongEtag.parse(UserImportPreviewEtag.from(previewA))));
			assertThat(revalidationEvaluating.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			StoredUserImportPreview storedB = preview(new UUID(0, 2));
			session.replace(storedB);
			UserImportPreviewView previewB = new UserImportPreviewView(storedB, 7);
			releaseRevalidation.countDown();

			assertThatThrownBy(() -> revalidation.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(service.get(ACTOR, previewB.preview().id()).preview()).isSameAs(previewB.preview());
			assertThatThrownBy(() -> service.get(ACTOR, previewA.preview().id()))
					.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		}
		finally {
			releaseRevalidation.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
		}
	}

	@Test
	void revalidationCannotReplaceADraftCreatedWhileEvaluationIsInFlight() throws Exception {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		CountDownLatch revalidationEvaluating = new CountDownLatch(1);
		CountDownLatch releaseRevalidation = new CountDownLatch(1);
		UserImportPreviewService service = new UserImportPreviewService(
				session,
				new FixedSnapshotReader(),
				(source, mappings, strategy, actorId, snapshot) -> {
					revalidationEvaluating.countDown();
					await(releaseRevalidation, "release revalidation after draft replacement");
					return EVALUATION;
				});
		StoredUserImportPreview stored = preview(new UUID(0, 3));
		session.replace(stored);
		UserImportPreviewView preview = new UserImportPreviewView(stored, 7);
		StoredUserImportDraft winningDraft = new StoredUserImportDraft(
				new UUID(0, 10),
				ACTOR,
				SOURCE,
				new UserImportDraftSettings(SETTINGS.mappings(), SETTINGS.existingEmailStrategy()),
				0);

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<UserImportPreviewView> revalidation = executor.submit(
					() -> service.revalidate(ACTOR, preview.preview().id(),
							StrongEtag.parse(UserImportPreviewEtag.from(preview))));
			assertThat(revalidationEvaluating.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

			session.replace(winningDraft);
			releaseRevalidation.countDown();

			assertThatThrownBy(() -> revalidation.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(session.current(ACTOR)).containsSame(winningDraft);
			assertThatThrownBy(() -> service.get(ACTOR, preview.preview().id()))
					.isInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
		}
		finally {
			releaseRevalidation.countDown();
		}
	}

	@Test
	void revalidationCannotReplaceAConfirmationCompletedWhileEvaluationIsInFlight() throws Exception {
		UserImportWorkflowSession session = new UserImportWorkflowSession();
		CountDownLatch revalidationEvaluating = new CountDownLatch(1);
		CountDownLatch releaseRevalidation = new CountDownLatch(1);
		UserImportPreviewService service = new UserImportPreviewService(
				session,
				new FixedSnapshotReader(),
				(source, mappings, strategy, actorId, snapshot) -> {
					revalidationEvaluating.countDown();
					await(releaseRevalidation, "release revalidation after confirmation");
					return EVALUATION;
				});
		StoredUserImportPreview initial = preview(new UUID(0, 4));
		session.replace(initial);
		UserImportPreviewView preview = new UserImportPreviewView(initial, 7);

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<UserImportPreviewView> revalidation = executor.submit(
					() -> service.revalidate(ACTOR, preview.preview().id(),
							StrongEtag.parse(UserImportPreviewEtag.from(preview))));
			assertThat(revalidationEvaluating.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			StoredUserImportPreview stored = preview.preview();
			assertThat(session.replacePreviewIfCurrent(ACTOR, stored, stored.withConfirmed())).isTrue();
			releaseRevalidation.countDown();

			assertThatThrownBy(() -> revalidation.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(session.current(ACTOR)).hasValueSatisfying(current ->
					assertThat(((StoredUserImportPreview) current).confirmed()).isTrue());
		}
		finally {
			releaseRevalidation.countDown();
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
						ACTOR, original.id(), StrongEtag.parse(etag)));
				assertThat(session.transitionReady.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
				StoredUserImportWorkflow winner = replacementIsPreview
						? preview(new UUID(0, 12))
						: new StoredUserImportDraft(
								new UUID(0, 13), ACTOR, SOURCE,
								new UserImportDraftSettings(SETTINGS.mappings(), ExistingEmailStrategy.ERROR), 0);
				session.replace(winner);
				session.releaseTransition.countDown();

				assertThatThrownBy(() -> transition.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
						.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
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
					ACTOR, original.id(), StrongEtag.parse(etag)));
			assertThat(session.transitionReady.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			assertThat(session.replacePreviewIfCurrent(ACTOR, original, original.withConfirmed())).isTrue();
			session.releaseTransition.countDown();

			assertThatThrownBy(() -> transition.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(((StoredUserImportPreview) session.current(ACTOR).orElseThrow()).confirmed()).isTrue();
		}
		finally {
			session.releaseTransition.countDown();
		}
	}

	@Test
	void appliedConfirmationCannotFinishWithThePreviewReopenedAsADraft() throws Exception {
		ConfirmationRaceSession session = new ConfirmationRaceSession();
		StoredUserImportPreview original = confirmablePreview(new UUID(0, 31));
		session.replace(original);
		UserImportConfirmationReceiptRepository receipts = mock(UserImportConfirmationReceiptRepository.class);
		UserImportConfirmationApplier applier = mock(UserImportConfirmationApplier.class);
		UserImportConfirmationResult applied = new UserImportConfirmationResult(
				original.id(), 1, 0, 1, 0, 8);
		when(receipts.findById(any())).thenReturn(Optional.empty());
		when(applier.confirm(any())).thenReturn(new ImportConfirmationOutcome(applied, true));
		UserImportConfirmationService confirmation = new UserImportConfirmationService(receipts, session, applier);
		UserImportPreviewDraftService drafts = new UserImportPreviewDraftService(
				session, new FixedSnapshotReader(), new UserImportDraftMappingPreviewer());
		StrongEtag etag = StrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(original, 7L)));

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<UserImportConfirmationResult> confirming = executor.submit(() -> confirmation.confirm(
					ACTOR, original.id(), new ImportIdempotencyKey(new UUID(0, 41)), etag));
			assertThat(session.confirmationAboutToMark.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			Future<UserImportDraftView> returningToMap = executor.submit(() -> {
				session.transitionThread.set(Thread.currentThread());
				return drafts.resume(ACTOR, original.id(), etag);
			});
			assertThat(session.transitionAttempting.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
			CompletableFuture.anyOf(session.confirmationSerialized, session.transitionFinished)
					.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
			session.releaseConfirmation.countDown();

			assertThat(confirming.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isEqualTo(applied);
			assertThatThrownBy(() -> returningToMap.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS))
					.hasRootCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
			assertThat(session.current(ACTOR)).hasValueSatisfying(current -> {
				assertThat(current).isInstanceOf(StoredUserImportPreview.class);
				assertThat(((StoredUserImportPreview) current).confirmed()).isTrue();
			});
		}
		finally {
			session.releaseConfirmation.countDown();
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

	private static StoredUserImportPreview confirmablePreview(UUID id) {
		UserImportProposal proposal = new UserImportProposal(
				new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of());
		return new StoredUserImportPreview(
				id, ACTOR, SETTINGS, SOURCE, 7L,
				List.of(), List.of(), List.of(), List.of(), 0, Optional.of(proposal));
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

	private static final class ConfirmationRaceSession extends UserImportWorkflowSession {

		private final CountDownLatch confirmationAboutToMark = new CountDownLatch(1);
		private final CountDownLatch releaseConfirmation = new CountDownLatch(1);
		private final CountDownLatch transitionAttempting = new CountDownLatch(1);
		private final CompletableFuture<Void> confirmationSerialized = new CompletableFuture<>();
		private final CompletableFuture<Void> transitionFinished = new CompletableFuture<>();
		private final AtomicReference<Thread> transitionThread = new AtomicReference<>();

		@Override
		public Optional<StoredUserImportWorkflow> current(UUID actorId) {
			if (Thread.currentThread() == transitionThread.get()) {
				transitionAttempting.countDown();
			}
			return super.current(actorId);
		}

		@Override
		public <T> Optional<T> withCurrentPreview(
				UUID actorId,
				UUID expectedId,
				Function<StoredUserImportPreview, T> operation) {
			return super.withCurrentPreview(actorId, expectedId, preview -> {
				confirmationSerialized.complete(null);
				return operation.apply(preview);
			});
		}

		@Override
		public boolean replacePreviewIfCurrent(
				UUID actorId,
				StoredUserImportPreview expected,
				StoredUserImportPreview replacement) {
			confirmationAboutToMark.countDown();
			await(releaseConfirmation, "release confirmation session update");
			return super.replacePreviewIfCurrent(actorId, expected, replacement);
		}

		@Override
		public boolean replacePreviewIfCurrent(
				UUID actorId,
				StoredUserImportPreview expected,
				StoredUserImportWorkflow replacement) {
			boolean replaced = super.replacePreviewIfCurrent(actorId, expected, replacement);
			transitionFinished.complete(null);
			return replaced;
		}
	}

	private static final class FixedSnapshotReader extends UserImportSnapshotReader {

		private FixedSnapshotReader() {
			super(null, null, null, null, null);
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

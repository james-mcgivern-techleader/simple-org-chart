package com.jm.simpleorgchart.importworkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class ImportWorkflowStoreTests {

	private static final UUID ACTOR = id(1);
	private static final UUID OTHER_ACTOR = id(2);

	private final ImportWorkflowStore<FakeWorkflow> store = new ImportWorkflowStore<>();

	@Test
	void currentStateIsVisibleOnlyToItsActor() {
		var draft = new FakeDraft(id(10), ACTOR, 0);

		store.replace(draft);

		assertThat(store.current(ACTOR)).containsSame(draft);
		assertThat(store.current(OTHER_ACTOR)).isEmpty();
	}

	@Test
	void successfulReplacementsAdvanceOneOpaqueVersion() {
		var draft = new FakeDraft(id(10), ACTOR, 0);
		var preview = new FakePreview(id(11), ACTOR);

		assertThat(store.version()).isZero();
		store.replace(draft);
		assertThat(store.version()).isEqualTo(1);
		assertThat(store.replaceIfUnchanged(ACTOR, 1, preview)).isTrue();
		assertThat(store.version()).isEqualTo(2);
		assertThat(store.replaceIfUnchanged(ACTOR, 1, draft)).isFalse();
		assertThat(store.version()).isEqualTo(2);
	}

	@Test
	void replacementByWorkflowIdCannotOverwriteANewerWorkflow() {
		var original = new FakeDraft(id(10), ACTOR, 0);
		var replacement = new FakePreview(id(11), ACTOR);
		var stale = new FakeDraft(id(12), ACTOR, 0);
		store.replace(original);

		assertThat(store.replaceIfCurrent(ACTOR, original.id(), replacement)).isTrue();
		assertThat(store.replaceIfCurrent(ACTOR, original.id(), stale)).isFalse();
		assertThat(store.current(ACTOR)).containsSame(replacement);
	}

	@Test
	void onlyOneDraftReplacementWinsForAnIdAndVersion() {
		var original = new FakeDraft(id(10), ACTOR, 0);
		var next = new FakeDraft(id(10), ACTOR, 1);
		var stale = new FakeDraft(id(10), ACTOR, 1);
		store.replace(original);

		assertThat(store.replaceDraftIfCurrent(ACTOR, original.id(), 0, next)).isTrue();
		assertThat(store.replaceDraftIfCurrent(ACTOR, original.id(), 0, stale)).isFalse();
		assertThat(store.current(ACTOR)).containsSame(next);
	}

	@Test
	void previewReplacementRequiresTheExactCapturedInstance() {
		var captured = new FakePreview(id(10), ACTOR);
		var equalButNotCaptured = new FakePreview(id(10), ACTOR);
		var replacement = new FakePreview(id(11), ACTOR);
		var another = new FakePreview(id(12), ACTOR);
		store.replace(captured);

		assertThat(store.replacePreviewIfCurrent(ACTOR, equalButNotCaptured, replacement)).isFalse();
		assertThat(store.replacePreviewIfCurrent(ACTOR, captured, replacement)).isTrue();
		assertThat(store.replacePreviewIfCurrent(ACTOR, captured, another)).isFalse();
		assertThat(store.current(ACTOR)).containsSame(replacement);
	}

	@Test
	void conditionalMutationsRejectForeignReplacementsBeforeInspectingCurrentState() {
		var foreign = new FakePreview(id(11), OTHER_ACTOR);
		var expected = new FakePreview(id(10), ACTOR);

		assertThatThrownBy(() -> store.replaceIfUnchanged(ACTOR, 0, foreign))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.replaceIfCurrent(ACTOR, id(99), foreign))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.replaceDraftIfCurrent(ACTOR, id(99), 0, foreign))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.replacePreviewIfCurrent(ACTOR, expected, foreign))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void previewOperationRunsWhileTheCapturedPreviewRemainsCurrent() throws Exception {
		var preview = new FakePreview(id(10), ACTOR);
		var replacement = new FakeDraft(id(11), ACTOR, 0);
		var operationEntered = new CountDownLatch(1);
		var releaseOperation = new CountDownLatch(1);
		store.replace(preview);

		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			var operation = executor.submit(() -> store.withCurrentPreview(ACTOR, preview.id(), FakePreview.class,
					captured -> {
						operationEntered.countDown();
						await(releaseOperation);
						return captured;
					}));
			assertThat(operationEntered.await(1, TimeUnit.SECONDS)).isTrue();
			var mutationThread = new AtomicReference<Thread>();
			var mutation = executor.submit(() -> {
				mutationThread.set(Thread.currentThread());
				store.replace(replacement);
			});
			awaitBlocked(mutationThread, Duration.ofSeconds(1));

			releaseOperation.countDown();

			assertThat(operation.get(1, TimeUnit.SECONDS)).containsSame(preview);
			mutation.get(1, TimeUnit.SECONDS);
			assertThat(store.current(ACTOR)).containsSame(replacement);
		}
	}

	@Test
	void previewOperationRejectsWrongTypeAndNullResults() {
		var draft = new FakeDraft(id(10), ACTOR, 0);
		var preview = new FakePreview(id(11), ACTOR);
		store.replace(draft);

		assertThat(store.withCurrentPreview(ACTOR, draft.id(), FakePreview.class, value -> value)).isEmpty();
		store.replace(preview);
		assertThatThrownBy(() -> store.withCurrentPreview(ACTOR, preview.id(), FakePreview.class, value -> null))
				.isInstanceOf(NullPointerException.class);
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(1, TimeUnit.SECONDS)) {
				throw new AssertionError("Timed out waiting for test release");
			}
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new AssertionError(exception);
		}
	}

	private static void awaitBlocked(AtomicReference<Thread> thread, Duration timeout) {
		long deadline = System.nanoTime() + timeout.toNanos();
		while ((thread.get() == null || thread.get().getState() != Thread.State.BLOCKED)
				&& System.nanoTime() < deadline) {
			Thread.onSpinWait();
		}
		assertThat(thread.get()).as("replacement waits for preview operation monitor")
				.isNotNull()
				.extracting(Thread::getState)
				.isEqualTo(Thread.State.BLOCKED);
	}

	private static UUID id(long value) {
		return new UUID(0, value);
	}

	private sealed interface FakeWorkflow extends ImportWorkflowState permits FakeDraft, FakePreview {
	}

	private record FakeDraft(UUID id, UUID actorId, long version) implements FakeWorkflow, ImportDraftState {
	}

	private record FakePreview(UUID id, UUID actorId) implements FakeWorkflow, ImportPreviewState {
	}
}

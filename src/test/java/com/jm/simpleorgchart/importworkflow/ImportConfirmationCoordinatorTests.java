package com.jm.simpleorgchart.importworkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ImportConfirmationCoordinatorTests {

	private static final UUID ACTOR = id(1);
	private static final UUID PREVIEW_ID = id(2);
	private static final ImportIdempotencyKey KEY = new ImportIdempotencyKey(id(3));
	private static final StrongEtag ETAG = StrongEtag.parse("\"preview-etag\"");
	private static final ConfirmationFingerprint FINGERPRINT = ConfirmationFingerprint.from(PREVIEW_ID, ETAG);
	private static final TestPreview PREVIEW = new TestPreview(PREVIEW_ID, ACTOR, false);
	private static final TestPreview CONFIRMED = new TestPreview(PREVIEW_ID, ACTOR, true);
	private static final TestResult RESULT = new TestResult(PREVIEW_ID, 7);
	private static final TestReceipt RECEIPT = new TestReceipt(FINGERPRINT, RESULT);

	private final ImportPreviewSession<TestPreview> session = mock();
	private final ImportConfirmationPort<TestPreview, TestReceipt, TestResult> port = mock();
	private final ImportConfirmationAudit<TestResult> audit = mock();
	private final ImportConfirmationCoordinator<TestPreview, TestReceipt, TestResult> coordinator =
			new ImportConfirmationCoordinator<>(ImportType.USERS, session, port, audit);

	@BeforeEach
	void defaultAuditStart() {
		when(audit.start()).thenReturn(41L);
	}

	@Test
	void matchingReceiptReplaysBeforeSessionAccess() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.of(RECEIPT));
		when(port.matches(RECEIPT, FINGERPRINT)).thenReturn(true);
		when(port.receiptResult(RECEIPT)).thenReturn(RESULT);

		assertThat(coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG)).isEqualTo(RESULT);

		verifyNoInteractions(session);
		verify(port, never()).apply(any());
		verify(audit).success(new ImportConfirmationOutcome<>(RESULT, false), 41L);
	}

	@Test
	void conflictingReceiptRejectsKeyReuseBeforeSessionAccess() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.of(RECEIPT));
		when(port.matches(RECEIPT, FINGERPRINT)).thenReturn(false);

		assertFailure(ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED);

		verifyNoInteractions(session);
		verify(port, never()).apply(any());
	}

	@Test
	void absentOrForeignPreviewRemainsIndistinguishablyNotFoundAfterRaceChecks() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.empty());
		when(session.withCurrentPreview(eq(ACTOR), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());
		when(port.findReceiptByPreviewAndActor(PREVIEW_ID, ACTOR)).thenReturn(Optional.empty());

		assertFailure(ImportProtocolFailure.PREVIEW_NOT_FOUND);

		verify(port, times(2)).findReceipt(ACTOR, KEY);
		verify(port, never()).apply(any());
	}

	@Test
	void domainConfirmabilityFailureStopsBeforeApplication() {
		givenClaimedPreview();
		doThrow(ImportProtocolException.of(ImportType.USERS, ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.when(port).requireConfirmable(PREVIEW);

		assertFailure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);

		verify(port, never()).apply(any());
		verify(session, never()).replacePreviewIfCurrent(any(), any(), any());
	}

	@Test
	void initialApplicationMarksOnlyTheExactCapturedPreviewConfirmed() {
		givenClaimedPreview();
		when(port.apply(any())).thenReturn(new ImportConfirmationOutcome<>(RESULT, true));
		when(port.confirmedCopy(PREVIEW)).thenReturn(CONFIRMED);
		when(session.replacePreviewIfCurrent(ACTOR, PREVIEW, CONFIRMED)).thenReturn(true);

		assertThat(coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG)).isEqualTo(RESULT);

		var order = inOrder(port, session);
		order.verify(port).requireConfirmable(PREVIEW);
		order.verify(port).apply(new ImportConfirmationRequest<>(ACTOR, KEY, FINGERPRINT, ETAG, PREVIEW));
		order.verify(port).confirmedCopy(PREVIEW);
		order.verify(session).replacePreviewIfCurrent(ACTOR, PREVIEW, CONFIRMED);
		verify(audit).success(new ImportConfirmationOutcome<>(RESULT, true), 41L);
	}

	@Test
	void concurrentApplierReplayReturnsItsResultWithoutMarkingSessionState() {
		givenClaimedPreview();
		when(port.apply(any())).thenReturn(new ImportConfirmationOutcome<>(RESULT, false));

		assertThat(coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG)).isEqualTo(RESULT);

		verify(session, never()).replacePreviewIfCurrent(any(), any(), any());
		verify(port, never()).confirmedCopy(any());
	}

	@Test
	void receiptCommittedWhileWaitingForSessionClaimReplaysExactly() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.empty(), Optional.of(RECEIPT));
		when(port.matches(RECEIPT, FINGERPRINT)).thenReturn(true);
		when(port.receiptResult(RECEIPT)).thenReturn(RESULT);
		givenClaimedPreviewWithoutReceiptStub();

		assertThat(coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG)).isEqualTo(RESULT);

		verify(port, never()).requireConfirmable(any());
		verify(port, never()).apply(any());
		verify(session, never()).replacePreviewIfCurrent(any(), any(), any());
	}

	@Test
	void receiptUnderASecondKeyMakesMissingSessionPreviewNotConfirmable() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.empty());
		when(session.withCurrentPreview(eq(ACTOR), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());
		when(port.findReceiptByPreviewAndActor(PREVIEW_ID, ACTOR)).thenReturn(Optional.of(RECEIPT));

		assertFailure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);

		verify(port, never()).apply(any());
	}

	@Test
	void unexpectedFailureBecomesSanitizedUnknownConfirmationOutcome() {
		givenClaimedPreview();
		doThrow(new IllegalStateException("private@example.test preview-etag " + PREVIEW_ID))
				.when(port).requireConfirmable(PREVIEW);

		assertThatThrownBy(() -> coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.CONFIRMATION_FAILED))
				.hasMessage("User import confirmation failed")
				.hasMessageNotContaining("private@example.test")
				.hasMessageNotContaining(PREVIEW_ID.toString())
				.hasMessageNotContaining(ETAG.value())
				.hasNoCause();
		verify(audit).failure(ImportProtocolFailure.CONFIRMATION_FAILED, 41L);
	}

	private void assertFailure(ImportProtocolFailure expected) {
		assertThatThrownBy(() -> coordinator.confirm(ACTOR, PREVIEW_ID, KEY, ETAG))
				.isInstanceOfSatisfying(ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(expected));
		verify(audit).failure(expected, 41L);
	}

	private void givenClaimedPreview() {
		when(port.findReceipt(ACTOR, KEY)).thenReturn(Optional.empty());
		givenClaimedPreviewWithoutReceiptStub();
	}

	private void givenClaimedPreviewWithoutReceiptStub() {
		doAnswer(invocation -> {
			Function<TestPreview, ?> operation = invocation.getArgument(2);
			return Optional.of(operation.apply(PREVIEW));
		}).when(session).withCurrentPreview(eq(ACTOR), eq(PREVIEW_ID), any());
	}

	private static UUID id(long value) {
		return new UUID(0, value);
	}

	private record TestPreview(UUID id, UUID actorId, boolean confirmed) implements ImportPreviewState {
	}

	private record TestReceipt(ConfirmationFingerprint fingerprint, TestResult result) {
	}

	private record TestResult(UUID previewId, int changed) {
	}
}

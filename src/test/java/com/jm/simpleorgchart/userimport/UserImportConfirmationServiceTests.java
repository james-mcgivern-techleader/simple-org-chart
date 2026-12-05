package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportConfirmationOutcome;
import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@ExtendWith(MockitoExtension.class)
@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class UserImportConfirmationServiceTests {

	private static final UUID ACTOR_ID = id(1);
	private static final UUID PREVIEW_ID = id(11);
	private static final UUID STORED_PREVIEW_ID = id(12);
	private static final ImportIdempotencyKey KEY =
			new ImportIdempotencyKey(id(21));
	private static final StrongEtag IF_MATCH =
			StrongEtag.parse("\"requested-preview-etag\"");
	private static final StrongEtag STORED_ETAG =
			StrongEtag.parse("\"stored-preview-etag\"");
	private static final Instant STORED_AT = Instant.parse("2026-10-29T12:34:56Z");
	private static final long CAPTURED_REVISION = 7;
	private static final UserImportProposal PROPOSAL = new UserImportProposal(
			new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of());
	private static final UserImportPreviewSettings SETTINGS = new UserImportPreviewSettings(
			FirstRow.DATA,
			new UserImportMappings("{0}", "{1}", "{2}", null, null, null, null),
			ExistingEmailStrategy.ERROR);
	private static final ParsedImportSource SOURCE =
			new ParsedImportSource(FirstRow.DATA, List.of(), 1, List.of());

	@Mock private UserImportConfirmationReceiptRepository receiptRepository;
	@Mock private UserImportWorkflowSession session;
	@Mock private UserImportConfirmationApplier applier;

	@Test
	void matchingActorKeyAndRequestFingerprintReplaysThePersistedResultBeforeSessionOrOrganisationAccess() {
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(PREVIEW_ID, 12, 4, 2, 1, 43);
		UserImportConfirmationReceipt receipt = receipt(PREVIEW_ID, IF_MATCH, persisted);
		when(receiptRepository.findById(receiptId())).thenReturn(Optional.of(receipt));

		UserImportConfirmationResult result = service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH);

		assertThat(result).isEqualTo(persisted);
		verify(receiptRepository).findById(receiptId());
		verifyNoInteractions(session, applier);
	}

	@Test
	void reusedActorKeyWithAnotherRequestRejectsWithoutExposingStoredRequestOrResult() {
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(STORED_PREVIEW_ID, 91, 82, 73, 64, 55);
		UserImportConfirmationReceipt receipt = receipt(STORED_PREVIEW_ID, STORED_ETAG, persisted);
		when(receiptRepository.findById(receiptId())).thenReturn(Optional.of(receipt));

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception -> {
					assertThat(exception.importType()).isEqualTo(ImportType.USERS);
					assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED);
				})
				.hasMessage("User import idempotency key has already been used")
				.hasMessageNotContaining(STORED_PREVIEW_ID.toString())
				.hasMessageNotContaining(STORED_ETAG.value())
				.hasMessageNotContaining(STORED_AT.toString())
				.hasMessageNotContaining("91")
				.hasMessageNotContaining("82")
				.hasMessageNotContaining("73")
				.hasMessageNotContaining("64")
				.hasMessageNotContaining("55");
		verify(receiptRepository).findById(receiptId());
		verifyNoInteractions(session, applier);
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(UnavailablePreview.class)
	void missingForeignAndReplacedPreviewsRecheckTheReceiptThenRemainIndistinguishablyNotFound(
			UnavailablePreview unavailable) {
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.empty(), Optional.empty());
		when(session.withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception -> {
					assertThat(exception.importType()).isEqualTo(ImportType.USERS);
					assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PREVIEW_NOT_FOUND);
				})
				.hasMessage("User import preview was not found");

		InOrder order = inOrder(receiptRepository, session);
		order.verify(receiptRepository).findById(receiptId());
		order.verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		order.verify(receiptRepository).findById(receiptId());
		order.verify(receiptRepository).findByPreviewIdAndIdActorId(PREVIEW_ID, ACTOR_ID);
		verify(session, never()).replacePreviewIfCurrent(any(), any(StoredUserImportPreview.class),
				any(StoredUserImportPreview.class));
		verifyNoMoreInteractions(receiptRepository, session);
		verifyNoInteractions(applier);
	}

	@Test
	void receiptCommittedBeforeReplacedPreviewIsObservedReplaysInsteadOfReturningNotFound() {
		StoredUserImportPreview replacement = confirmablePreview(STORED_PREVIEW_ID);
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(PREVIEW_ID, 3, 2, 1, 1, 8);
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.empty(), Optional.of(receipt(PREVIEW_ID, IF_MATCH, persisted)));
		when(session.withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());

		assertThat(service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH)).isEqualTo(persisted);

		InOrder order = inOrder(receiptRepository, session);
		order.verify(receiptRepository).findById(receiptId());
		order.verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		order.verify(receiptRepository).findById(receiptId());
		verifyNoMoreInteractions(receiptRepository, session);
		verifyNoInteractions(applier);
	}

	@Test
	void currentDraftRechecksTheReceiptThenRemainsIndistinguishablyNotFound() {
		StoredUserImportDraft draft = new StoredUserImportDraft(
				PREVIEW_ID, ACTOR_ID, SOURCE, UserImportDraftSettings.blank(), 0);
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.empty(), Optional.empty());
		when(session.withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PREVIEW_NOT_FOUND))
				.hasMessage("User import preview was not found");

		InOrder order = inOrder(receiptRepository, session);
		order.verify(receiptRepository).findById(receiptId());
		order.verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		order.verify(receiptRepository).findById(receiptId());
		order.verify(receiptRepository).findByPreviewIdAndIdActorId(PREVIEW_ID, ACTOR_ID);
		verifyNoMoreInteractions(receiptRepository, session);
		verifyNoInteractions(applier);
	}

	@Test
	void receiptCommittedWithAnotherFingerprintBeforeMissingPreviewIsObservedRejectsKeyReuse() {
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(STORED_PREVIEW_ID, 91, 82, 73, 64, 55);
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.empty(), Optional.of(receipt(STORED_PREVIEW_ID, STORED_ETAG, persisted)));
		when(session.withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED))
				.hasMessage("User import idempotency key has already been used");

		InOrder order = inOrder(receiptRepository, session);
		order.verify(receiptRepository).findById(receiptId());
		order.verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		order.verify(receiptRepository).findById(receiptId());
		verifyNoMoreInteractions(receiptRepository, session);
		verifyNoInteractions(applier);
	}

	@Test
	void previewWithoutAnAcceptedProposalIsNotConfirmableBeforeRevisionOrApplierAccess() {
		StoredUserImportPreview preview = preview(PREVIEW_ID, ACTOR_ID, Optional.empty(), false);
		givenNoReceiptAndCurrent(preview);

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.hasMessage("User import preview is not confirmable");
		verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		verify(session, never()).replacePreviewIfCurrent(any(), any(StoredUserImportPreview.class),
				any(StoredUserImportPreview.class));
		verifyNoInteractions(applier);
	}

	@Test
	void alreadyConfirmedSessionPreviewIsRejectedBeforeRevisionOrApplierAccess() {
		StoredUserImportPreview preview = preview(PREVIEW_ID, ACTOR_ID, Optional.of(PROPOSAL), true);
		givenNoReceiptAndCurrent(preview);

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.hasMessage("User import preview is not confirmable");
		verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		verify(receiptRepository, times(2)).findById(receiptId());
		verify(session, never()).replacePreviewIfCurrent(any(), any(StoredUserImportPreview.class),
				any(StoredUserImportPreview.class));
		verifyNoInteractions(applier);
	}

	@Test
	void receiptCommittedBeforeConfirmedSessionStateIsObservedReplaysInsteadOfConflicting() {
		StoredUserImportPreview preview = preview(PREVIEW_ID, ACTOR_ID, Optional.of(PROPOSAL), true);
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(PREVIEW_ID, 3, 2, 1, 1, 8);
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.empty(), Optional.of(receipt(PREVIEW_ID, IF_MATCH, persisted)));
		givenCurrentClaimSucceeds(preview);

		assertThat(service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH)).isEqualTo(persisted);

		verify(receiptRepository, times(2)).findById(receiptId());
		verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		verifyNoInteractions(applier);
	}

	@Test
	void successfulInitialApplyUsesTheExactValidatedCommandThenConfirmsOnlyThatSessionPreview() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(preview, CAPTURED_REVISION);
		UserImportConfirmationResult committed =
				new UserImportConfirmationResult(PREVIEW_ID, 3, 2, 1, 1, 8);
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenReturn(new ImportConfirmationOutcome(committed, true));
		when(session.replacePreviewIfCurrent(ACTOR_ID, preview, preview.withConfirmed())).thenReturn(true);

		UserImportConfirmationResult result =
				service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag);

		assertThat(result).isEqualTo(committed);
		ArgumentCaptor<UserImportConfirmationCommand> command =
				ArgumentCaptor.forClass(UserImportConfirmationCommand.class);
		InOrder order = inOrder(receiptRepository, session, applier);
		order.verify(receiptRepository).findById(receiptId());
		order.verify(session).withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any());
		order.verify(receiptRepository).findById(receiptId());
		order.verify(applier).confirm(command.capture());
		order.verify(session).replacePreviewIfCurrent(ACTOR_ID, preview, preview.withConfirmed());
		assertThat(command.getValue()).isEqualTo(new UserImportConfirmationCommand(
				ACTOR_ID,
				KEY,
				ConfirmationFingerprint.from(PREVIEW_ID, acceptedEtag),
				acceptedEtag,
				preview));
		verifyNoMoreInteractions(receiptRepository, session, applier);
	}

	@Test
	void authoritativeApplierPreconditionFailureDoesNotMutateTheSession() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(preview, CAPTURED_REVISION);
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenThrow(ImportProtocolException.of(
				ImportType.USERS, ImportProtocolFailure.PRECONDITION_FAILED));

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED));
		verify(applier).confirm(any());
		verify(session, never()).replacePreviewIfCurrent(any(), any(StoredUserImportPreview.class),
				any(StoredUserImportPreview.class));
	}

	@Test
	void concurrentApplierReplayReturnsItsPersistedResultWithoutConfirmingTheSession() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(preview, CAPTURED_REVISION);
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(PREVIEW_ID, 3, 2, 1, 1, 8);
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenReturn(new ImportConfirmationOutcome(persisted, false));

		assertThat(service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag)).isEqualTo(persisted);
		verify(session, never()).replacePreviewIfCurrent(any(), any(StoredUserImportPreview.class),
				any(StoredUserImportPreview.class));
	}

	@Test
	void sessionReplacementBeforeConfirmationIsClaimedPreventsTheApply() {
		StoredUserImportPreview original = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(original, CAPTURED_REVISION);
		when(receiptRepository.findById(receiptId())).thenReturn(Optional.empty(), Optional.empty());
		when(session.withCurrentPreview(eq(ACTOR_ID), eq(PREVIEW_ID), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag))
				.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
						assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PREVIEW_NOT_FOUND));

		verify(receiptRepository, times(2)).findById(receiptId());
		verifyNoInteractions(applier);
	}

	@Test
	void logsAppliedOutcomeWithCountsChangeFlagAndElapsedTimeOnly() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(preview, CAPTURED_REVISION);
		UserImportConfirmationResult committed =
				new UserImportConfirmationResult(PREVIEW_ID, 3, 2, 1, 1, 8);
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenReturn(new ImportConfirmationOutcome(committed, true));
		when(session.replacePreviewIfCurrent(ACTOR_ID, preview, preview.withConfirmed())).thenReturn(true);

		try (ConfirmationLogCapture logs = new ConfirmationLogCapture()) {
			service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag);

			assertSanitized(logs.single(),
					"operation=user_import_confirmation outcome=applied createdUsers=3 updatedUsers=2 "
							+ "createdJobRoles=1 createdTeams=1 changed=true elapsedMs=\\d+");
		}
	}

	@Test
	void logsReplayedNoOpOutcomeWithStoredCountsChangeFlagAndElapsedTimeOnly() {
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(PREVIEW_ID, 0, 0, 0, 0, 43);
		when(receiptRepository.findById(receiptId())).thenReturn(Optional.of(receipt(PREVIEW_ID, IF_MATCH, persisted)));

		try (ConfirmationLogCapture logs = new ConfirmationLogCapture()) {
			service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH);

			assertSanitized(logs.single(),
					"operation=user_import_confirmation outcome=replayed createdUsers=0 updatedUsers=0 "
							+ "createdJobRoles=0 createdTeams=0 changed=false elapsedMs=\\d+");
		}
	}

	@Test
	void logsPreconditionFailureWithoutRequestOrImportData() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenThrow(ImportProtocolException.of(
				ImportType.USERS, ImportProtocolFailure.PRECONDITION_FAILED));

		try (ConfirmationLogCapture logs = new ConfirmationLogCapture()) {
			assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
					.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
							assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED));

			assertSanitized(logs.single(),
					"operation=user_import_confirmation outcome=precondition_failed elapsedMs=\\d+");
		}
	}

	@Test
	void logsIdempotencyConflictWithoutStoredOrRequestedData() {
		UserImportConfirmationResult persisted =
				new UserImportConfirmationResult(STORED_PREVIEW_ID, 91, 82, 73, 64, 55);
		when(receiptRepository.findById(receiptId()))
				.thenReturn(Optional.of(receipt(STORED_PREVIEW_ID, STORED_ETAG, persisted)));

		try (ConfirmationLogCapture logs = new ConfirmationLogCapture()) {
			assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, IF_MATCH))
					.isInstanceOfSatisfying(ImportProtocolException.class, exception ->
							assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED));

			assertSanitized(logs.single(),
					"operation=user_import_confirmation outcome=idempotency_conflict elapsedMs=\\d+");
		}
	}

	@Test
	void logsUnexpectedFailureWithoutExceptionOrImportData() {
		StoredUserImportPreview preview = confirmablePreview(PREVIEW_ID);
		StrongEtag acceptedEtag = etag(preview, CAPTURED_REVISION);
		RuntimeException failure = new IllegalStateException(
				"private-user-name private@example.test private-team private-role persistence-projection-secret");
		givenNoReceiptAndCurrent(preview);
		when(applier.confirm(any())).thenThrow(failure);

		try (ConfirmationLogCapture logs = new ConfirmationLogCapture()) {
			assertThatThrownBy(() -> service().confirm(ACTOR_ID, PREVIEW_ID, KEY, acceptedEtag))
					.isNotSameAs(failure)
					.hasMessage("User import confirmation failed")
					.hasNoCause();

			assertSanitized(logs.single(),
					"operation=user_import_confirmation outcome=failed elapsedMs=\\d+");
		}
	}

	private static void assertSanitized(ILoggingEvent event, String expectedPattern) {
		String message = event.getFormattedMessage();
		String fingerprint = HexFormat.of().formatHex(
				ConfirmationFingerprint.from(PREVIEW_ID, IF_MATCH).bytes());
		assertThat(message).matches(expectedPattern)
				.doesNotContain(
						ACTOR_ID.toString(),
						PREVIEW_ID.toString(),
						STORED_PREVIEW_ID.toString(),
						KEY.value().toString(),
						IF_MATCH.value(),
						STORED_ETAG.value(),
						fingerprint,
						"ConfirmationFingerprint",
						"{0}", "{1}", "{2}",
						"private-user-name", "private@example.test", "private-team", "private-role",
						"persistence-projection-secret");
		assertThat(event.getThrowableProxy()).isNull();
	}

	private static final class ConfirmationLogCapture implements AutoCloseable {

		private final Logger logger = (Logger) LoggerFactory.getLogger(UserImportConfirmationService.class);
		private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

		private ConfirmationLogCapture() {
			appender.start();
			logger.addAppender(appender);
		}

		private ILoggingEvent single() {
			assertThat(appender.list).hasSize(1);
			return appender.list.getFirst();
		}

		@Override
		public void close() {
			logger.detachAppender(appender);
			appender.stop();
		}
	}

	private UserImportConfirmationService service() {
		return service(session);
	}

	private UserImportConfirmationService service(UserImportWorkflowSession previewSession) {
		return new UserImportConfirmationService(receiptRepository, previewSession, applier);
	}

	private void givenNoReceiptAndCurrent(StoredUserImportPreview preview) {
		when(receiptRepository.findById(receiptId())).thenReturn(Optional.empty());
		givenCurrentClaimSucceeds(preview);
	}

	private void givenCurrentClaimSucceeds(StoredUserImportPreview preview) {
		doAnswer(invocation -> {
			Function<StoredUserImportPreview, ?> operation = invocation.getArgument(2);
			return Optional.of(operation.apply(preview));
		}).when(session).withCurrentPreview(eq(ACTOR_ID), eq(preview.id()), any());
	}

	private static UserImportConfirmationReceipt receipt(
			UUID fingerprintPreviewId,
			StrongEtag fingerprintEtag,
			UserImportConfirmationResult result) {
		return UserImportConfirmationReceipt.create(
				ACTOR_ID,
				KEY,
				ConfirmationFingerprint.from(fingerprintPreviewId, fingerprintEtag),
				result,
				STORED_AT);
	}

	private static ConfirmationReceiptId receiptId() {
		return new ConfirmationReceiptId(ACTOR_ID, KEY.value());
	}

	private static StoredUserImportPreview confirmablePreview(UUID previewId) {
		return preview(previewId, ACTOR_ID, Optional.of(PROPOSAL), false);
	}

	private static StoredUserImportPreview preview(
			UUID previewId,
			UUID actorId,
			Optional<UserImportProposal> proposal,
			boolean confirmed) {
		return new StoredUserImportPreview(
				previewId,
				actorId,
				SETTINGS,
				SOURCE,
				CAPTURED_REVISION,
				List.of(),
				List.of(),
				List.of(),
				List.of(),
				0,
				proposal,
				confirmed);
	}

	private static StrongEtag etag(StoredUserImportPreview preview, long currentRevision) {
		return StrongEtag.parse(
				UserImportPreviewEtag.from(new UserImportPreviewView(preview, currentRevision)));
	}

	private static UUID id(long value) {
		return new UUID(0, value);
	}

	private enum UnavailablePreview {
		MISSING, FOREIGN, REPLACED
	}
}

package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

@Service
public class UserImportPreviewService {

	private static final Logger LOGGER = LoggerFactory.getLogger(UserImportPreviewService.class);
	private static final String COMPLETED_EVENT = "user_import_preview_completed";

	private final UserImportWorkflowSession session;
	private final UserImportSnapshotReader snapshotReader;
	private final Evaluator evaluator;

	@Autowired
	public UserImportPreviewService(
			UserImportWorkflowSession session,
			UserImportSnapshotReader snapshotReader) {
		this(session, snapshotReader, new UserImportEngine()::evaluate);
	}

	UserImportPreviewService(
			UserImportWorkflowSession session,
			UserImportSnapshotReader snapshotReader,
			Evaluator evaluator) {
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.snapshotReader = Objects.requireNonNull(snapshotReader, "Snapshot reader is required");
		this.evaluator = Objects.requireNonNull(evaluator, "Import evaluator is required");
	}

	UserImportPreviewView evaluate(
			UUID actorId,
			ParsedImportSource source,
			UserImportPreviewSettings settings) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(source, "Parsed import source is required");
		Objects.requireNonNull(settings, "Preview settings are required");
		RevisionedUserImportSnapshot revisionedSnapshot = snapshotReader.read();
		UserImportPreviewEvaluation evaluation = evaluator.evaluate(
				source,
				settings.mappings(),
				settings.existingEmailStrategy(),
				actorId,
				revisionedSnapshot.snapshot());
		StoredUserImportPreview preview = stored(
				actorId, settings, source, revisionedSnapshot.organisationRevision(), evaluation);
		return new UserImportPreviewView(preview, snapshotReader.currentRevision());
	}

	public UserImportPreviewView get(UUID actorId, UUID previewId) {
		StoredUserImportPreview preview = current(actorId, previewId);
		return new UserImportPreviewView(preview, snapshotReader.currentRevision());
	}

	public UserImportPreviewView revalidate(UUID actorId, UUID previewId, StrongEtag ifMatch) {
		long startedAt = System.nanoTime();
		StoredUserImportPreview current = current(actorId, previewId);
		UserImportPreviewView currentView = new UserImportPreviewView(current, snapshotReader.currentRevision());
		if (!UserImportPreviewEtag.from(currentView).equals(ifMatch.value())) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		if (current.confirmed()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}

		RevisionedUserImportSnapshot revisionedSnapshot = snapshotReader.read();
		UserImportPreviewSettings settings = current.settings();
		UserImportPreviewEvaluation evaluation = evaluator.evaluate(
				current.source(),
				settings.mappings(),
				settings.existingEmailStrategy(),
				actorId,
				revisionedSnapshot.snapshot());
		StoredUserImportPreview replacement = stored(
				actorId, settings, current.source(), revisionedSnapshot.organisationRevision(), evaluation);
		UserImportPreviewView result = new UserImportPreviewView(replacement, snapshotReader.currentRevision());

		if (!session.replacePreviewIfCurrent(actorId, current, replacement)) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		logCompleted("revalidate", result, startedAt);
		return result;
	}

	private StoredUserImportPreview current(UUID actorId, UUID previewId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(previewId, "Preview ID is required");
		return session.current(actorId)
				.filter(StoredUserImportPreview.class::isInstance)
				.map(StoredUserImportPreview.class::cast)
				.filter(preview -> preview.id().equals(previewId))
				.orElseThrow(() -> failure(ImportProtocolFailure.PREVIEW_NOT_FOUND));
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
	}

	private static StoredUserImportPreview stored(
			UUID actorId,
			UserImportPreviewSettings settings,
			ParsedImportSource source,
			long capturedRevision,
			UserImportPreviewEvaluation evaluation) {
		return new StoredUserImportPreview(
				UuidV7Generator.generate(),
				actorId,
				settings,
				source,
				capturedRevision,
				evaluation.rows(),
				evaluation.issues(),
				evaluation.newTeams(),
				evaluation.newJobRoles(),
				evaluation.proposedAdministratorCount(),
				evaluation.proposal());
	}

	private static void logCompleted(String operation, UserImportPreviewView result, long startedAt) {
		long elapsedMilliseconds = Math.max(0, System.nanoTime() - startedAt) / 1_000_000;
		LOGGER.atInfo()
				.addKeyValue("operation", operation)
				.addKeyValue("valid", result.valid())
				.addKeyValue("stale_at_response", result.stale())
				.addKeyValue("row_count", result.preview().parsedRowCount())
				.addKeyValue("elapsed_milliseconds", elapsedMilliseconds)
				.log(COMPLETED_EVENT);
	}

	@FunctionalInterface
	interface Evaluator {
		UserImportPreviewEvaluation evaluate(
				ParsedImportSource source,
				UserImportMappings mappings,
				ExistingEmailStrategy strategy,
				UUID actorId,
				UserImportSnapshot snapshot);
	}
}

package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Service
public class UserImportPreviewService {

	private static final Logger LOGGER = LoggerFactory.getLogger(UserImportPreviewService.class);
	private static final String COMPLETED_EVENT = "user_import_preview_completed";

	private final UserImportWorkflowSession session;
	private final UserImportSnapshotReader snapshotReader;
	private final Parser parser;
	private final Evaluator evaluator;

	@Autowired
	public UserImportPreviewService(
			UserImportWorkflowSession session,
			UserImportSnapshotReader snapshotReader) {
		this(session, snapshotReader, new CsvImportParser()::parse, new UserImportEngine()::evaluate);
	}

	UserImportPreviewService(
			UserImportWorkflowSession session,
			UserImportSnapshotReader snapshotReader,
			Parser parser,
			Evaluator evaluator) {
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.snapshotReader = Objects.requireNonNull(snapshotReader, "Snapshot reader is required");
		this.parser = Objects.requireNonNull(parser, "Import parser is required");
		this.evaluator = Objects.requireNonNull(evaluator, "Import evaluator is required");
	}

	public UserImportPreviewView create(
			UUID actorId,
			byte[] csvBytes,
			UserImportPreviewSettings settings) {
		long startedAt = System.nanoTime();
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(csvBytes, "CSV bytes are required");
		Objects.requireNonNull(settings, "Preview settings are required");

		CsvParsingResult parsing = parser.parse(csvBytes, settings.firstRow());
		UserImportPreviewView result;
		if (parsing instanceof CsvParsingResult.Rejected(List<UserImportIssue> issues)) {
			StoredUserImportPreview preview = new StoredUserImportPreview(
					UuidV7Generator.generate(), actorId, settings, null, null,
					List.of(), issues, List.of(), List.of(), 0, Optional.empty());
			result = new UserImportPreviewView(preview, null);
		} else {
			ParsedImportSource source = ((CsvParsingResult.Parsed) parsing).source();
			result = evaluate(actorId, source, settings);
		}

		session.replace(result.preview());
		logCompleted("create", result, startedAt);
		return result;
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
		Long currentRevision = preview.capturedOrganisationRevision() == null
				? null
				: snapshotReader.currentRevision();
		return new UserImportPreviewView(preview, currentRevision);
	}

	public UserImportPreviewView revalidate(UUID actorId, UUID previewId) {
		long startedAt = System.nanoTime();
		StoredUserImportPreview current = current(actorId, previewId);
		if (!current.revalidatable()) {
			throw new UserImportPreviewNotRevalidatableException();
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
			throw new UserImportPreviewChangedException();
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
				.orElseThrow(UserImportPreviewNotFoundException::new);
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
	interface Parser {
		CsvParsingResult parse(byte[] csvBytes, FirstRow firstRow);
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

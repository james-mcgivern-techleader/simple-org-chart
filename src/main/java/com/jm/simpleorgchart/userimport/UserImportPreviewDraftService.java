package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Service
public class UserImportPreviewDraftService {

	private final UserImportWorkflowSession session;
	private final UserImportSnapshotReader snapshotReader;
	private final UserImportDraftMappingPreviewer mappingPreviewer;

	public UserImportPreviewDraftService(
			UserImportWorkflowSession session,
			UserImportSnapshotReader snapshotReader,
			UserImportDraftMappingPreviewer mappingPreviewer) {
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.snapshotReader = Objects.requireNonNull(snapshotReader, "Snapshot reader is required");
		this.mappingPreviewer = Objects.requireNonNull(mappingPreviewer, "Mapping previewer is required");
	}

	public UserImportDraftView resume(
			UUID actorId,
			UUID previewId,
			StrongEtag ifMatch) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(previewId, "Preview ID is required");
		Objects.requireNonNull(ifMatch, "Preview ETag is required");
		StoredUserImportPreview preview = current(actorId, previewId);
		if (preview.confirmed()) {
			throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		}
		UserImportPreviewView view = new UserImportPreviewView(preview, snapshotReader.currentRevision());
		if (!UserImportPreviewEtag.from(view).equals(ifMatch.value())) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}

		UserImportDraftSettings settings = new UserImportDraftSettings(
				preview.settings().mappings(), preview.settings().existingEmailStrategy());
		StoredUserImportDraft draft = new StoredUserImportDraft(
				UuidV7Generator.generate(), actorId, preview.source(), settings, 0);
		UserImportDraftView result = new UserImportDraftView(
				draft, mappingPreviewer.preview(draft.source(), draft.settings()));
		if (!session.replacePreviewIfCurrent(actorId, preview, draft)) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		return result;
	}

	private StoredUserImportPreview current(UUID actorId, UUID previewId) {
		return session.current(actorId)
				.filter(StoredUserImportPreview.class::isInstance)
				.map(StoredUserImportPreview.class::cast)
				.filter(preview -> preview.id().equals(previewId))
				.orElseThrow(() -> failure(ImportProtocolFailure.PREVIEW_NOT_FOUND));
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
	}
}

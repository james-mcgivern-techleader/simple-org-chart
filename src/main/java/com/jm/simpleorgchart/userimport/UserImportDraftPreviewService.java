package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class UserImportDraftPreviewService {

	private final UserImportWorkflowSession session;
	private final UserImportDraftMappingPreviewer mappingPreviewer;
	private final UserImportPreviewService previewService;

	public UserImportDraftPreviewService(
			UserImportWorkflowSession session,
			UserImportDraftMappingPreviewer mappingPreviewer,
			UserImportPreviewService previewService) {
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.mappingPreviewer = Objects.requireNonNull(mappingPreviewer, "Mapping previewer is required");
		this.previewService = Objects.requireNonNull(previewService, "Preview service is required");
	}

	public UserImportDraftPreviewResult generate(
			UUID actorId,
			UUID draftId,
			UserImportDraftEtag ifMatch) {
		Objects.requireNonNull(ifMatch, "Draft ETag is required");
		StoredUserImportDraft current = current(actorId, draftId);
		if (!ifMatch.draftId().equals(draftId) || ifMatch.version() != current.version()) {
			throw new UserImportDraftChangedException();
		}

		UserImportDraftMappingPreview mappingPreview = mappingPreviewer.preview(
				current.source(), current.settings());
		if (mappingPreview.issues().stream()
				.anyMatch(issue -> issue.phase() == UserImportIssuePhase.MAPPING)) {
			return new UserImportDraftPreviewResult.MappingRejected(
					new UserImportDraftView(current, mappingPreview));
		}

		UserImportPreviewSettings settings = new UserImportPreviewSettings(
				current.source().firstRow(),
				current.settings().mappings(),
				current.settings().existingEmailStrategy());
		UserImportPreviewView preview = previewService.evaluate(actorId, current.source(), settings);
		if (!session.replaceDraftIfCurrent(
				actorId, draftId, ifMatch.version(), preview.preview())) {
			throw new UserImportDraftChangedException();
		}
		return new UserImportDraftPreviewResult.Created(preview);
	}

	private StoredUserImportDraft current(UUID actorId, UUID draftId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(draftId, "Draft ID is required");
		return session.current(actorId)
				.filter(StoredUserImportDraft.class::isInstance)
				.map(StoredUserImportDraft.class::cast)
				.filter(draft -> draft.id().equals(draftId))
				.orElseThrow(UserImportDraftNotFoundException::new);
	}
}

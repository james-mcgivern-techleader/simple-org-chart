package com.jm.simpleorgchart.userimport;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

@Service
public class UserImportDraftService {

	private final UserImportWorkflowSession session;
	private final UserImportDraftMappingPreviewer mappingPreviewer;
	private final CsvImportParser parser = new CsvImportParser();

	public UserImportDraftService(
			UserImportWorkflowSession session,
			UserImportDraftMappingPreviewer mappingPreviewer) {
		this.session = Objects.requireNonNull(session, "Workflow session is required");
		this.mappingPreviewer = Objects.requireNonNull(mappingPreviewer, "Mapping previewer is required");
	}

	public UserImportDraftView create(
			UUID actorId,
			byte[] csvBytes,
			FirstRow firstRow,
			Optional<UUID> inheritFrom) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(csvBytes, "CSV bytes are required");
		Objects.requireNonNull(firstRow, "First row mode is required");
		Objects.requireNonNull(inheritFrom, "Inherited workflow ID is required");

		CsvParsingResult parsing = parser.parse(csvBytes, firstRow);
		if (parsing instanceof CsvParsingResult.Rejected(List<UserImportIssue> issues)) {
			throw new InvalidDraftException(issues);
		}
		ParsedImportSource source = ((CsvParsingResult.Parsed) parsing).source();
		InheritedSettings inherited = inheritFrom
				.map(id -> inheritedSettings(actorId, id, source))
				.orElseGet(() -> new InheritedSettings(UserImportDraftSettings.blank(), Set.of()));
		StoredUserImportDraft draft = new StoredUserImportDraft(
				UuidV7Generator.generate(), actorId, source, inherited.settings(), 0);
		UserImportDraftView result = view(draft, inherited.clearedMappings());

		if (inheritFrom.isPresent()) {
			if (!session.replaceIfCurrent(actorId, inheritFrom.orElseThrow(), draft)) {
				throw failure(ImportProtocolFailure.WORKFLOW_CHANGED);
			}
		} else {
			session.replace(draft);
		}
		return result;
	}

	public Optional<UserImportDraftView> currentDraft(UUID actorId) {
		return currentWorkflow(actorId)
				.filter(StoredUserImportDraft.class::isInstance)
				.map(StoredUserImportDraft.class::cast)
				.map(this::view);
	}

	public Optional<StoredUserImportWorkflow> currentWorkflow(UUID actorId) {
		return session.current(actorId);
	}

	public UserImportDraftView get(UUID actorId, UUID draftId) {
		return view(current(actorId, draftId), Set.of());
	}

	public UserImportDraftView updateSettings(
			UUID actorId,
			UUID draftId,
			UserImportDraftEtag ifMatch,
			UserImportDraftSettings settings) {
		Objects.requireNonNull(ifMatch, "Draft ETag is required");
		Objects.requireNonNull(settings, "Draft settings are required");
		StoredUserImportDraft current = current(actorId, draftId);
		if (!ifMatch.draftId().equals(draftId) || ifMatch.version() != current.version()) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		requireBounded(settings);
		StoredUserImportDraft replacement = new StoredUserImportDraft(
				current.id(),
				current.actorId(),
				current.source(),
				settings,
				Math.incrementExact(current.version()));
		UserImportDraftView result = view(replacement, Set.of());
		if (!session.replaceDraftIfCurrent(actorId, draftId, ifMatch.version(), replacement)) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		return result;
	}

	private StoredUserImportDraft current(UUID actorId, UUID draftId) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(draftId, "Draft ID is required");
		return session.current(actorId)
				.filter(StoredUserImportDraft.class::isInstance)
				.map(StoredUserImportDraft.class::cast)
				.filter(draft -> draft.id().equals(draftId))
				.orElseThrow(() -> failure(ImportProtocolFailure.DRAFT_NOT_FOUND));
	}

	private InheritedSettings inheritedSettings(UUID actorId, UUID workflowId, ParsedImportSource source) {
		StoredUserImportWorkflow workflow = session.current(actorId)
				.filter(candidate -> candidate.id().equals(workflowId))
				.orElseThrow(() -> failure(ImportProtocolFailure.DRAFT_NOT_FOUND));
		UserImportDraftSettings settings = switch (workflow) {
			case StoredUserImportDraft draft -> draft.settings();
			case StoredUserImportPreview preview -> new UserImportDraftSettings(
					preview.settings().mappings(), preview.settings().existingEmailStrategy());
		};
		return compatible(settings, source);
	}

	private static InheritedSettings compatible(UserImportDraftSettings settings, ParsedImportSource source) {
		UserImportMappings mappings = settings.mappings();
		EnumSet<UserImportField> cleared = EnumSet.noneOf(UserImportField.class);
		String fullName = compatibleTemplate(
				mappings.fullNameTemplate(), UserImportField.FULL_NAME, source, cleared);
		String email = compatibleTemplate(mappings.emailTemplate(), UserImportField.EMAIL, source, cleared);
		String jobRole = compatibleTemplate(
				mappings.jobRoleNameTemplate(), UserImportField.JOB_ROLE_NAME, source, cleared);
		String managerEmail = compatibleTemplate(
				mappings.managerEmailTemplate(), UserImportField.MANAGER_EMAIL, source, cleared);
		String teamName = compatibleTemplate(
				mappings.teamNameTemplate(), UserImportField.TEAM_NAME, source, cleared);
		String supplierName = compatibleTemplate(
				mappings.supplierNameTemplate(), UserImportField.SUPPLIER_NAME, source, cleared);
		AdministratorMapping administrator = compatibleAdministrator(mappings, source, cleared);
		UserImportMappings compatibleMappings = new UserImportMappings(
				fullName,
				email,
				jobRole,
				managerEmail,
				teamName,
				supplierName,
				administrator.column(),
				administrator.fixed());
		return new InheritedSettings(
				new UserImportDraftSettings(compatibleMappings, settings.existingEmailStrategy()), cleared);
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
	}

	private static void requireBounded(UserImportDraftSettings settings) {
		UserImportMappings mappings = settings.mappings();
		String[] values = {
				mappings.fullNameTemplate(),
				mappings.emailTemplate(),
				mappings.jobRoleNameTemplate(),
				mappings.managerEmailTemplate(),
				mappings.teamNameTemplate(),
				mappings.supplierNameTemplate(),
				mappings.isAdminColumn()
		};
		for (String value : values) {
			if (value != null && value.length() > ImportTemplateCompiler.MAX_TEMPLATE_CODE_UNITS) {
				throw new IllegalArgumentException("Import mapping values must not exceed 1,000 characters");
			}
		}
	}

	private static String compatibleTemplate(
			String template,
			UserImportField field,
			ParsedImportSource source,
			Set<UserImportField> cleared) {
		if (template == null) {
			return null;
		}
		List<UserImportIssue> issues = new ArrayList<>();
		new ImportTemplateCompiler().compileField(template, field, source, issues);
		if (issues.isEmpty()) {
			return template;
		}
		cleared.add(field);
		return null;
	}

	private static AdministratorMapping compatibleAdministrator(
			UserImportMappings mappings,
			ParsedImportSource source,
			Set<UserImportField> cleared) {
		if (mappings.isAdminColumn() == null && mappings.fixedIsAdmin() == null) {
			return new AdministratorMapping(null, null);
		}
		if (mappings.isAdminColumn() == null && mappings.fixedIsAdmin() != null) {
			return new AdministratorMapping(null, mappings.fixedIsAdmin());
		}
		List<UserImportIssue> issues = new ArrayList<>();
		new ImportTemplateCompiler().compileAdministratorMapping(mappings, source, issues);
		if (issues.isEmpty()) {
			return new AdministratorMapping(mappings.isAdminColumn(), mappings.fixedIsAdmin());
		}
		cleared.add(UserImportField.IS_ADMIN);
		return new AdministratorMapping(null, null);
	}

	private UserImportDraftView view(StoredUserImportDraft draft, Set<UserImportField> clearedMappings) {
		return new UserImportDraftView(
				draft, mappingPreviewer.preview(draft.source(), draft.settings()), clearedMappings);
	}

	UserImportDraftView view(StoredUserImportDraft draft) {
		return view(draft, Set.of());
	}

	public static final class InvalidDraftException extends RuntimeException {

		private final List<UserImportIssue> issues;

		private InvalidDraftException(List<UserImportIssue> issues) {
			super("User import draft is invalid");
			this.issues = List.copyOf(Objects.requireNonNull(issues, "Draft issues are required"));
		}

		public List<UserImportIssue> issues() {
			return issues;
		}
	}

	private record InheritedSettings(
			UserImportDraftSettings settings,
			Set<UserImportField> clearedMappings) {

		private InheritedSettings {
			clearedMappings = Set.copyOf(clearedMappings);
		}
	}

	private record AdministratorMapping(String column, Boolean fixed) {
	}
}

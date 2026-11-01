package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;
import com.jm.simpleorgchart.user.UserRole;

final class ImportRowProcessor {

	private static final int NAME_MAX_CODE_UNITS = 200;
	private static final int EMAIL_MAX_CODE_UNITS = 320;
	private static final RenderedFieldPolicy NAME_POLICY =
			new RenderedFieldPolicy(NAME_MAX_CODE_UNITS, Character::isWhitespace);
	private static final RenderedFieldPolicy EMAIL_POLICY =
			new RenderedFieldPolicy(EMAIL_MAX_CODE_UNITS, codePoint -> codePoint <= 0x20);
	private static final RenderedFieldPolicy MANAGER_EMAIL_POLICY =
			new RenderedFieldPolicy(EMAIL_MAX_CODE_UNITS, Character::isWhitespace);
	private static final RenderedFieldPolicy SUPPLIER_POLICY =
			new RenderedFieldPolicy(SupplierNames.MAX_LENGTH, SupplierNames::isNormalizationWhitespace);

	ProcessedImportRows process(
			ParsedImportSource source,
			CompiledImportMappings mappings,
			ExistingEmailStrategy strategy,
			UserImportSnapshot snapshot) {
		Objects.requireNonNull(source, "Parsed import source is required");
		Objects.requireNonNull(mappings, "Compiled mappings are required");
		Objects.requireNonNull(strategy, "Existing email strategy is required");
		Objects.requireNonNull(snapshot, "User import snapshot is required");

		List<UserImportIssue> issues = new ArrayList<>();
		List<RowIdentity> identities = renderEmailIdentities(source.rows(), mappings.emailTemplate(), issues);
		Set<Long> duplicateRecords = classifyDuplicateEmails(identities, issues);
		Map<String, ImportUserSnapshot> existingUsers = existingUsersByEmail(snapshot);
		List<ProcessedImportRow> rows = new ArrayList<>();
		List<ImportCandidate> candidates = new ArrayList<>();

		for (RowIdentity identity : identities) {
			if (duplicateRecords.contains(identity.row().recordNumber())) {
				rows.add(shortCircuitedRow(identity, UserImportRowAction.INVALID, null));
				continue;
			}
			ImportUserSnapshot existingUser = identity.email() == null
					? null
					: existingUsers.get(identity.email().value());
			if (existingUser != null && strategy == ExistingEmailStrategy.ERROR) {
				issues.add(issue(identity.row(), UserImportField.EMAIL,
						UserImportIssueCode.EXISTING_EMAIL_CONFLICT, null));
				rows.add(shortCircuitedRow(identity, UserImportRowAction.INVALID, existingUser.id()));
				continue;
			}
			if (existingUser != null && strategy == ExistingEmailStrategy.SKIP) {
				rows.add(shortCircuitedRow(identity, UserImportRowAction.SKIP, existingUser.id()));
				continue;
			}
			UUID existingUserId = existingUser == null ? null : existingUser.id();
			rows.add(processApplicableRow(identity, mappings, existingUserId, issues, candidates));
		}

		issues.sort(UserImportIssue.ORDER);
		return new ProcessedImportRows(rows, candidates, issues);
	}

	private static ProcessedImportRow shortCircuitedRow(
			RowIdentity identity,
			UserImportRowAction action,
			UUID existingUserId) {
		return new ProcessedImportRow(identity.row().recordNumber(), action, existingUserId,
				new UserImportRowValues(null, emailValue(identity.email()), null, null, null, null, null));
	}

	private static List<RowIdentity> renderEmailIdentities(
			List<CsvImportRow> rows,
			CompiledImportTemplate emailTemplate,
			List<UserImportIssue> issues) {
		List<RowIdentity> identities = new ArrayList<>(rows.size());
		for (CsvImportRow row : rows) {
			String rendered = renderedValue(renderField(emailTemplate, row, UserImportField.EMAIL), row,
					UserImportField.EMAIL, issues);
			EmailAddress email = rendered == null ? null : EmailAddress.of(rendered);
			identities.add(new RowIdentity(row, email));
		}
		return identities;
	}

	private static Set<Long> classifyDuplicateEmails(
			List<RowIdentity> identities,
			List<UserImportIssue> issues) {
		Map<EmailAddress, List<RowIdentity>> byEmail = new HashMap<>();
		for (RowIdentity identity : identities) {
			if (identity.email() != null) {
				byEmail.computeIfAbsent(identity.email(), ignored -> new ArrayList<>()).add(identity);
			}
		}

		Set<Long> duplicateRecords = new HashSet<>();
		for (List<RowIdentity> group : byEmail.values()) {
			if (group.size() < 2) {
				continue;
			}
			for (RowIdentity duplicate : group) {
				duplicateRecords.add(duplicate.row().recordNumber());
				issues.add(issue(duplicate.row(), UserImportField.EMAIL,
						UserImportIssueCode.DUPLICATE_CSV_EMAIL, null));
			}
		}
		return duplicateRecords;
	}

	private static Map<String, ImportUserSnapshot> existingUsersByEmail(UserImportSnapshot snapshot) {
		Map<String, ImportUserSnapshot> users = new HashMap<>();
		for (ImportUserSnapshot user : snapshot.users()) {
			users.put(user.email().value(), user);
		}
		return users;
	}

	private static ProcessedImportRow processApplicableRow(
			RowIdentity identity,
			CompiledImportMappings mappings,
			UUID existingUserId,
			List<UserImportIssue> issues,
			List<ImportCandidate> candidates) {
		CsvImportRow row = identity.row();
		int issueCountBeforeFields = issues.size();
		String fullName = renderedValue(renderField(mappings.fullNameTemplate(), row, UserImportField.FULL_NAME),
				row, UserImportField.FULL_NAME, issues);
		String managerEmailValue = renderedValue(
				renderField(mappings.managerEmailTemplate(), row, UserImportField.MANAGER_EMAIL),
				row, UserImportField.MANAGER_EMAIL, issues);
		EmailAddress managerEmail = managerEmailValue == null ? null : EmailAddress.of(managerEmailValue);
		String teamName = renderedValue(renderField(mappings.teamNameTemplate(), row, UserImportField.TEAM_NAME),
				row, UserImportField.TEAM_NAME, issues);
		String jobRoleName = renderedValue(
				renderField(mappings.jobRoleNameTemplate(), row, UserImportField.JOB_ROLE_NAME),
				row, UserImportField.JOB_ROLE_NAME, issues);
		String supplierName = renderedValue(
				renderField(mappings.supplierNameTemplate(), row, UserImportField.SUPPLIER_NAME),
				row, UserImportField.SUPPLIER_NAME, issues);
		Boolean isAdmin = renderAdministrator(mappings.administratorMapping(), row, issues);

		UserImportRowAction applicableAction = existingUserId == null
				? UserImportRowAction.CREATE
				: UserImportRowAction.REPLACE;
		boolean valid = identity.email() != null && issues.size() == issueCountBeforeFields;
		if (valid) {
			Set<UserRole> roles = isAdmin
					? Set.of(USER, ADMIN)
					: Set.of(USER);
			candidates.add(new ImportCandidate(row.recordNumber(), existingUserId, fullName, identity.email(), managerEmail,
					teamName, jobRoleName, supplierName, roles));
		}
		return new ProcessedImportRow(row.recordNumber(), valid ? applicableAction : UserImportRowAction.INVALID,
				existingUserId, new UserImportRowValues(fullName, emailValue(identity.email()), emailValue(managerEmail),
						teamName, jobRoleName, supplierName, isAdmin));
	}

	private static String emailValue(EmailAddress email) {
		return email == null ? null : email.value();
	}

	static TemplateRenderResult renderField(
			CompiledImportTemplate template,
			CsvImportRow row,
			UserImportField field) {
		if (template == null) {
			return new TemplateRenderResult.Rendered("");
		}
		RenderedFieldPolicy policy = switch (field) {
			case FULL_NAME, TEAM_NAME, JOB_ROLE_NAME -> NAME_POLICY;
			case EMAIL -> EMAIL_POLICY;
			case MANAGER_EMAIL -> MANAGER_EMAIL_POLICY;
			case SUPPLIER_NAME -> SUPPLIER_POLICY;
			case IS_ADMIN -> throw new IllegalArgumentException("Administrator mapping is not a template");
		};
		TemplateRenderResult rendered = template.render(row, policy);
		if (!(rendered instanceof TemplateRenderResult.Rendered result)) {
			return rendered;
		}
		String value = result.value();
		if (value.isEmpty() && isRequired(field)) {
			return new TemplateRenderResult.Invalid(UserImportIssueCode.REQUIRED_VALUE);
		}
		if (field == UserImportField.EMAIL || field == UserImportField.MANAGER_EMAIL) {
			if (value.isEmpty()) {
				return result;
			}
			try {
				return new TemplateRenderResult.Rendered(EmailAddress.of(value).value());
			} catch (IllegalArgumentException exception) {
				return new TemplateRenderResult.Invalid(UserImportIssueCode.INVALID_EMAIL);
			}
		}
		if (field == UserImportField.SUPPLIER_NAME) {
			String normalized = SupplierNames.normalize(value);
			return new TemplateRenderResult.Rendered(normalized == null ? "" : normalized);
		}
		return result;
	}

	private static boolean isRequired(UserImportField field) {
		return field == UserImportField.FULL_NAME || field == UserImportField.EMAIL
				|| field == UserImportField.JOB_ROLE_NAME;
	}

	private static String renderedValue(
			TemplateRenderResult result,
			CsvImportRow row,
			UserImportField field,
			List<UserImportIssue> issues) {
		if (result instanceof TemplateRenderResult.TooLong) {
			issues.add(issue(row, field, UserImportIssueCode.VALUE_TOO_LONG, null));
			return null;
		}
		if (result instanceof TemplateRenderResult.Invalid invalid) {
			issues.add(issue(row, field, invalid.code(), null));
			return null;
		}
		String value = ((TemplateRenderResult.Rendered) result).value();
		return value.isEmpty() ? null : value;
	}

	static Boolean renderAdministrator(
			CompiledAdministratorMapping mapping,
			CsvImportRow row,
			List<UserImportIssue> issues) {
		if (mapping instanceof CompiledAdministratorMapping.Fixed fixed) {
			return fixed.value();
		}
		CompiledAdministratorMapping.Column column = (CompiledAdministratorMapping.Column) mapping;
		String value = row.values().get(column.index()).strip();
		if (value.isEmpty()) {
			issues.add(issue(row, UserImportField.IS_ADMIN, UserImportIssueCode.REQUIRED_VALUE,
					column.header(), column.sourceColumn()));
			return null;
		}
		if (value.equalsIgnoreCase("true")) {
			return true;
		}
		if (value.equalsIgnoreCase("false")) {
			return false;
		}
		issues.add(issue(row, UserImportField.IS_ADMIN, UserImportIssueCode.INVALID_BOOLEAN,
				column.header(), column.sourceColumn()));
		return null;
	}

	private static UserImportIssue issue(
			CsvImportRow row,
			UserImportField field,
			UserImportIssueCode code,
			String sourceHeader) {
		return new UserImportIssue(code, UserImportIssuePhase.ROW, row.recordNumber(), field, sourceHeader, code.message());
	}

	private static UserImportIssue issue(
			CsvImportRow row,
			UserImportField field,
			UserImportIssueCode code,
			String sourceHeader,
			Integer sourceColumn) {
		return new UserImportIssue(code, UserImportIssuePhase.ROW, row.recordNumber(), field, sourceHeader, sourceColumn,
				code.message());
	}

	private record RowIdentity(CsvImportRow row, EmailAddress email) {
	}
}

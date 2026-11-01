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
			EmailAddress email = renderEmail(emailTemplate, row, UserImportField.EMAIL, true, EMAIL_POLICY, issues);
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
		String fullName = renderName(mappings.fullNameTemplate(), row, UserImportField.FULL_NAME, true, issues);
		EmailAddress managerEmail = renderEmail(
				mappings.managerEmailTemplate(), row, UserImportField.MANAGER_EMAIL, false,
				MANAGER_EMAIL_POLICY, issues);
		String teamName = renderName(mappings.teamNameTemplate(), row, UserImportField.TEAM_NAME, false, issues);
		String jobRoleName = renderName(
				mappings.jobRoleNameTemplate(), row, UserImportField.JOB_ROLE_NAME, true, issues);
		String supplierName = renderSupplierName(mappings.supplierNameTemplate(), row, issues);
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

	private static String renderName(
			CompiledImportTemplate template,
			CsvImportRow row,
			UserImportField field,
			boolean required,
			List<UserImportIssue> issues) {
		String value = render(template, row, field, required, NAME_POLICY, issues);
		return value == null || value.isEmpty() ? null : value;
	}

	private static String renderSupplierName(
			CompiledImportTemplate template,
			CsvImportRow row,
			List<UserImportIssue> issues) {
		String value = render(template, row, UserImportField.SUPPLIER_NAME, false, SUPPLIER_POLICY, issues);
		return SupplierNames.normalize(value);
	}

	private static EmailAddress renderEmail(
			CompiledImportTemplate template,
			CsvImportRow row,
			UserImportField field,
			boolean required,
			RenderedFieldPolicy policy,
			List<UserImportIssue> issues) {
		String value = render(template, row, field, required, policy, issues);
		if (value == null || value.isEmpty()) {
			return null;
		}
		try {
			return EmailAddress.of(value);
		} catch (IllegalArgumentException exception) {
			issues.add(issue(row, field, UserImportIssueCode.INVALID_EMAIL, null));
			return null;
		}
	}

	private static String render(
			CompiledImportTemplate template,
			CsvImportRow row,
			UserImportField field,
			boolean required,
			RenderedFieldPolicy policy,
			List<UserImportIssue> issues) {
		if (template == null) {
			return null;
		}
		TemplateRenderResult result = template.render(row, policy);
		if (result instanceof TemplateRenderResult.TooLong) {
			issues.add(issue(row, field, UserImportIssueCode.VALUE_TOO_LONG, null));
			return null;
		}
		String value = ((TemplateRenderResult.Rendered) result).value();
		if (required && value.isEmpty()) {
			issues.add(issue(row, field, UserImportIssueCode.REQUIRED_VALUE, null));
		}
		return value;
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

package com.jm.simpleorgchart.userimport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

final class ImportTemplateCompiler {

	private static final int MAX_TEMPLATE_CODE_UNITS = 1_000;
	private static final int MAX_TEMPLATE_TOKENS = 100;

	MappingCompilationResult compile(UserImportMappings mappings, List<String> headers) {
		Objects.requireNonNull(mappings, "Mappings are required");
		Objects.requireNonNull(headers, "Headers are required");
		Map<String, Integer> headerIndices = headerIndices(headers);
		List<UserImportIssue> issues = new ArrayList<>();

		CompiledImportTemplate fullName = compileRequired(mappings.fullNameTemplate(), UserImportField.FULL_NAME, headerIndices, issues);
		CompiledImportTemplate email = compileRequired(mappings.emailTemplate(), UserImportField.EMAIL, headerIndices, issues);
		CompiledImportTemplate managerEmail = compileOptional(mappings.managerEmailTemplate(), UserImportField.MANAGER_EMAIL, headerIndices, issues);
		CompiledImportTemplate teamName = compileOptional(mappings.teamNameTemplate(), UserImportField.TEAM_NAME, headerIndices, issues);
		CompiledImportTemplate jobRoleName = compileRequired(mappings.jobRoleNameTemplate(), UserImportField.JOB_ROLE_NAME, headerIndices, issues);
		CompiledImportTemplate supplierName = compileOptional(mappings.supplierNameTemplate(), UserImportField.SUPPLIER_NAME, headerIndices, issues);
		Integer isAdminColumn = compileDirectColumn(mappings.isAdminColumn(), headerIndices, issues);

		if (!issues.isEmpty()) {
			return new MappingCompilationResult.Rejected(issues);
		}
		return new MappingCompilationResult.Compiled(new CompiledImportMappings(fullName, email, jobRoleName, managerEmail,
				teamName, supplierName, isAdminColumn, headers.get(isAdminColumn)));
	}

	private static Map<String, Integer> headerIndices(List<String> headers) {
		Map<String, Integer> indices = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (int index = 0; index < headers.size(); index++) {
			indices.put(headers.get(index), index);
		}
		return indices;
	}

	private static CompiledImportTemplate compileRequired(String template, UserImportField field, Map<String, Integer> headerIndices,
			List<UserImportIssue> issues) {
		if (template == null) {
			issues.add(issue(UserImportIssueCode.MISSING_MAPPING, field, null));
			return null;
		}
		return compileTemplate(template, field, headerIndices, issues);
	}

	private static CompiledImportTemplate compileOptional(String template, UserImportField field, Map<String, Integer> headerIndices,
			List<UserImportIssue> issues) {
		return template == null ? null : compileTemplate(template, field, headerIndices, issues);
	}

	private static CompiledImportTemplate compileTemplate(String template, UserImportField field, Map<String, Integer> headerIndices,
			List<UserImportIssue> issues) {
		if (template.length() > MAX_TEMPLATE_CODE_UNITS) {
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null));
			return null;
		}
		if (template.strip().isEmpty()) {
			issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null));
			return null;
		}

		List<CompiledImportTemplate.TemplateToken> tokens = new ArrayList<>();
		StringBuilder literal = new StringBuilder();
		for (int index = 0; index < template.length();) {
			char character = template.charAt(index);
			if (character == '{') {
				if (isEscapedBrace(template, index, '{')) {
					literal.append('{');
					index += 2;
					continue;
				}
				addLiteral(tokens, literal);
				int closingBrace = template.indexOf('}', index + 1);
				if (closingBrace < 0 || template.substring(index + 1, closingBrace).indexOf('{') >= 0) {
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null));
					return null;
				}
				String header = template.substring(index + 1, closingBrace).strip();
				if (header.isEmpty()) {
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null));
					return null;
				}
				Integer columnIndex = headerIndices.get(header);
				if (columnIndex == null) {
					issues.add(issue(UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER, field, header));
					return null;
				}
				tokens.add(new CompiledImportTemplate.ColumnToken(columnIndex));
				if (tokens.size() > MAX_TEMPLATE_TOKENS) {
					issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null));
					return null;
				}
				index = closingBrace + 1;
			} else if (character == '}') {
				if (!isEscapedBrace(template, index, '}')) {
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null));
					return null;
				}
				literal.append('}');
				index += 2;
			} else {
				literal.append(character);
				index++;
			}
		}
		addLiteral(tokens, literal);
		if (tokens.size() > MAX_TEMPLATE_TOKENS) {
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null));
			return null;
		}
		return new CompiledImportTemplate(tokens);
	}

	private static boolean isEscapedBrace(String template, int index, char brace) {
		return index + 1 < template.length() && template.charAt(index + 1) == brace;
	}

	private static void addLiteral(List<CompiledImportTemplate.TemplateToken> tokens, StringBuilder literal) {
		if (!literal.isEmpty()) {
			tokens.add(new CompiledImportTemplate.LiteralToken(literal.toString()));
			literal.setLength(0);
		}
	}

	private static Integer compileDirectColumn(String column, Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		if (column == null) {
			issues.add(issue(UserImportIssueCode.MISSING_MAPPING, UserImportField.IS_ADMIN, null));
			return null;
		}
		if (column.length() > MAX_TEMPLATE_CODE_UNITS) {
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, UserImportField.IS_ADMIN, null));
			return null;
		}
		String header = column.strip();
		if (header.isEmpty() || header.indexOf('{') >= 0 || header.indexOf('}') >= 0) {
			issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, UserImportField.IS_ADMIN, null));
			return null;
		}
		Integer columnIndex = headerIndices.get(header);
		if (columnIndex == null) {
			issues.add(issue(UserImportIssueCode.UNKNOWN_DIRECT_COLUMN, UserImportField.IS_ADMIN, header));
		}
		return columnIndex;
	}

	private static UserImportIssue issue(UserImportIssueCode code, UserImportField field, String sourceHeader) {
		return new UserImportIssue(code, UserImportIssuePhase.MAPPING, null, field, sourceHeader, code.message());
	}
}

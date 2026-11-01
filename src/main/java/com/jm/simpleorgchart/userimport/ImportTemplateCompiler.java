package com.jm.simpleorgchart.userimport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

final class ImportTemplateCompiler {

	private static final int MAX_TEMPLATE_CODE_UNITS = 1_000;
	private static final int MAX_TEMPLATE_TOKENS = 100;

	MappingCompilationResult compile(UserImportMappings mappings, ParsedImportSource source) {
		Objects.requireNonNull(mappings, "Mappings are required");
		Objects.requireNonNull(source, "Parsed import source is required");
		Map<String, Integer> headerIndices = headerIndices(source.headers());
		List<UserImportIssue> issues = new ArrayList<>();

		CompiledImportTemplate fullName = compileRequired(mappings.fullNameTemplate(), UserImportField.FULL_NAME, source,
				headerIndices, issues);
		CompiledImportTemplate email = compileRequired(mappings.emailTemplate(), UserImportField.EMAIL, source,
				headerIndices, issues);
		CompiledImportTemplate managerEmail = compileOptional(mappings.managerEmailTemplate(), UserImportField.MANAGER_EMAIL,
				source, headerIndices, issues);
		CompiledImportTemplate teamName = compileOptional(mappings.teamNameTemplate(), UserImportField.TEAM_NAME, source,
				headerIndices, issues);
		CompiledImportTemplate jobRoleName = compileRequired(mappings.jobRoleNameTemplate(), UserImportField.JOB_ROLE_NAME,
				source, headerIndices, issues);
		CompiledImportTemplate supplierName = compileOptional(mappings.supplierNameTemplate(), UserImportField.SUPPLIER_NAME,
				source, headerIndices, issues);
		CompiledAdministratorMapping administratorMapping = compileAdministratorMapping(mappings, source, headerIndices,
				issues);

		if (!issues.isEmpty()) {
			return new MappingCompilationResult.Rejected(issues);
		}
		return new MappingCompilationResult.Compiled(new CompiledImportMappings(fullName, email, jobRoleName, managerEmail,
				teamName, supplierName, administratorMapping));
	}

	CompiledImportTemplate compileField(
			String template,
			UserImportField field,
			ParsedImportSource source,
			List<UserImportIssue> issues) {
		Objects.requireNonNull(field, "Import field is required");
		Objects.requireNonNull(source, "Parsed import source is required");
		Objects.requireNonNull(issues, "Issues are required");
		Map<String, Integer> headerIndices = headerIndices(source.headers());
		return switch (field) {
			case FULL_NAME, EMAIL, JOB_ROLE_NAME -> compileRequired(template, field, source, headerIndices, issues);
			case MANAGER_EMAIL, TEAM_NAME, SUPPLIER_NAME -> compileOptional(template, field, source, headerIndices, issues);
			case IS_ADMIN -> throw new IllegalArgumentException("Administrator mapping is not a template");
		};
	}

	CompiledAdministratorMapping compileAdministratorMapping(
			UserImportMappings mappings,
			ParsedImportSource source,
			List<UserImportIssue> issues) {
		Objects.requireNonNull(mappings, "Mappings are required");
		Objects.requireNonNull(source, "Parsed import source is required");
		Objects.requireNonNull(issues, "Issues are required");
		return compileAdministratorMapping(mappings, source, headerIndices(source.headers()), issues);
	}

	private static CompiledAdministratorMapping compileAdministratorMapping(UserImportMappings mappings,
			ParsedImportSource source, Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		if (mappings.isAdminColumn() != null && mappings.fixedIsAdmin() != null) {
			issues.add(issue(UserImportIssueCode.MULTIPLE_ADMINISTRATOR_MAPPINGS, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		if (mappings.fixedIsAdmin() != null) {
			return new CompiledAdministratorMapping.Fixed(mappings.fixedIsAdmin());
		}
		DirectColumn column = compileDirectColumn(mappings.isAdminColumn(), source, headerIndices, issues);
		return column == null ? null
				: new CompiledAdministratorMapping.Column(column.index(), column.header(), column.sourceColumn());
	}

	private static Map<String, Integer> headerIndices(List<String> headers) {
		Map<String, Integer> indices = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (int index = 0; index < headers.size(); index++) {
			indices.put(headers.get(index), index);
		}
		return indices;
	}

	private static CompiledImportTemplate compileRequired(String template, UserImportField field, ParsedImportSource source,
			Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		if (template == null) {
			issues.add(issue(UserImportIssueCode.MISSING_MAPPING, field, null, null));
			return null;
		}
		return compileTemplate(template, field, source, headerIndices, issues);
	}

	private static CompiledImportTemplate compileOptional(String template, UserImportField field, ParsedImportSource source,
			Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		return template == null ? null : compileTemplate(template, field, source, headerIndices, issues);
	}

	private static CompiledImportTemplate compileTemplate(String template, UserImportField field, ParsedImportSource source,
			Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		if (template.length() > MAX_TEMPLATE_CODE_UNITS) {
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null, null));
			return null;
		}
		if (template.strip().isEmpty()) {
			issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null, null));
			return null;
		}

		List<CompiledImportTemplate.TemplateToken> tokens = new ArrayList<>();
		StringBuilder literal = new StringBuilder();
		for (int index = 0; index < template.length();) {
			if (template.startsWith("#{", index) && !isEscapedBrace(template, index + 1, '{')) {
				addLiteral(tokens, literal);
				PositionalReference reference = compilePositionalReference(template, index, source.columnCount(), field, issues);
				if (reference == null) {
					return null;
				}
				tokens.add(new CompiledImportTemplate.ColumnToken(reference.sourceColumn() - 1));
				if (tokens.size() > MAX_TEMPLATE_TOKENS) {
					issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null, null));
					return null;
				}
				index = reference.endIndex();
				continue;
			}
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
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null, null));
					return null;
				}
				String header = template.substring(index + 1, closingBrace).strip();
				if (header.isEmpty()) {
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null, null));
					return null;
				}
				if (source.firstRow() == FirstRow.DATA) {
					issues.add(issue(UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED, field, null, null));
					return null;
				}
				Integer columnIndex = headerIndices.get(header);
				if (columnIndex == null) {
					issues.add(issue(UserImportIssueCode.UNKNOWN_TEMPLATE_HEADER, field, header, null));
					return null;
				}
				tokens.add(new CompiledImportTemplate.ColumnToken(columnIndex));
				if (tokens.size() > MAX_TEMPLATE_TOKENS) {
					issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null, null));
					return null;
				}
				index = closingBrace + 1;
			} else if (character == '}') {
				if (!isEscapedBrace(template, index, '}')) {
					issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, field, null, null));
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
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, field, null, null));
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

	private static DirectColumn compileDirectColumn(String column, ParsedImportSource source,
			Map<String, Integer> headerIndices, List<UserImportIssue> issues) {
		if (column == null) {
			issues.add(issue(UserImportIssueCode.MISSING_MAPPING, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		if (column.length() > MAX_TEMPLATE_CODE_UNITS) {
			issues.add(issue(UserImportIssueCode.MAPPING_TOO_COMPLEX, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		String header = column.strip();
		if (header.startsWith("#{")) {
			int closingBrace = header.indexOf('}', 2);
			if (closingBrace != header.length() - 1) {
				issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, UserImportField.IS_ADMIN, null, null));
				return null;
			}
			PositionalReference reference = compilePositionalReference(header, 0, source.columnCount(),
					UserImportField.IS_ADMIN, issues);
			return reference == null ? null : new DirectColumn(reference.sourceColumn() - 1, null,
					reference.sourceColumn());
		}
		if (header.contains("#{")) {
			issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		if (source.firstRow() == FirstRow.DATA) {
			issues.add(issue(UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		if (header.isEmpty() || header.indexOf('{') >= 0 || header.indexOf('}') >= 0) {
			issues.add(issue(UserImportIssueCode.INVALID_TEMPLATE, UserImportField.IS_ADMIN, null, null));
			return null;
		}
		Integer columnIndex = headerIndices.get(header);
		if (columnIndex == null) {
			issues.add(issue(UserImportIssueCode.UNKNOWN_DIRECT_COLUMN, UserImportField.IS_ADMIN, header, null));
			return null;
		}
		return new DirectColumn(columnIndex, source.headers().get(columnIndex), null);
	}

	private static PositionalReference compilePositionalReference(String template, int startIndex, int columnCount,
			UserImportField field, List<UserImportIssue> issues) {
		int closingBrace = template.indexOf('}', startIndex + 2);
		if (closingBrace < 0) {
			issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, field, null, null));
			return null;
		}
		int digitsStart = startIndex + 2;
		if (digitsStart == closingBrace || template.charAt(digitsStart) == '0') {
			issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, field, null, null));
			return null;
		}

		int sourceColumn = 0;
		for (int index = digitsStart; index < closingBrace; index++) {
			char digitCharacter = template.charAt(index);
			if (digitCharacter < '0' || digitCharacter > '9') {
				issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, field, null, null));
				return null;
			}
			int digit = digitCharacter - '0';
			if (sourceColumn > (Integer.MAX_VALUE - digit) / 10) {
				issues.add(issue(UserImportIssueCode.INVALID_COLUMN_REFERENCE, field, null, null));
				return null;
			}
			sourceColumn = sourceColumn * 10 + digit;
		}
		if (sourceColumn > columnCount) {
			issues.add(issue(UserImportIssueCode.COLUMN_OUT_OF_RANGE, field, null, sourceColumn));
			return null;
		}
		return new PositionalReference(sourceColumn, closingBrace + 1);
	}

	private static UserImportIssue issue(UserImportIssueCode code, UserImportField field, String sourceHeader,
			Integer sourceColumn) {
		return new UserImportIssue(code, UserImportIssuePhase.MAPPING, null, field, sourceHeader, sourceColumn,
				code.message());
	}

	private record PositionalReference(int sourceColumn, int endIndex) {
	}

	private record DirectColumn(int index, String header, Integer sourceColumn) {
	}
}

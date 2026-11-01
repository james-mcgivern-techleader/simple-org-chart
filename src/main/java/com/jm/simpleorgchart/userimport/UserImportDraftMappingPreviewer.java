package com.jm.simpleorgchart.userimport;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
public class UserImportDraftMappingPreviewer {

	private static final int SAMPLE_LIMIT = 5;
	private static final List<UserImportField> TEMPLATE_FIELDS = List.of(
			UserImportField.FULL_NAME,
			UserImportField.EMAIL,
			UserImportField.MANAGER_EMAIL,
			UserImportField.TEAM_NAME,
			UserImportField.JOB_ROLE_NAME,
			UserImportField.SUPPLIER_NAME);

	public UserImportDraftMappingPreview preview(ParsedImportSource source, UserImportDraftSettings settings) {
		Objects.requireNonNull(source, "Parsed import source is required");
		Objects.requireNonNull(settings, "Draft settings are required");
		ImportTemplateCompiler compiler = new ImportTemplateCompiler();
		Map<UserImportField, List<String>> samples = emptySamples();
		List<UserImportIssue> issues = new ArrayList<>();
		List<CsvImportRow> sampleRows = source.rows().stream().limit(SAMPLE_LIMIT).toList();

		for (UserImportField field : TEMPLATE_FIELDS) {
			CompiledImportTemplate template = compiler.compileField(
					template(settings.mappings(), field), field, source, issues);
			if (template != null) {
				renderSamples(field, template, sampleRows, samples.get(field), issues);
			}
		}

		CompiledAdministratorMapping administratorMapping = compiler.compileAdministratorMapping(
				settings.mappings(), source, issues);
		if (administratorMapping != null) {
			for (CsvImportRow row : sampleRows) {
				Boolean rendered = ImportRowProcessor.renderAdministrator(administratorMapping, row, issues);
				if (rendered != null) {
					samples.get(UserImportField.IS_ADMIN).add(rendered.toString());
				}
			}
		}

		issues.sort(UserImportIssue.ORDER);
		return new UserImportDraftMappingPreview(samples, issues);
	}

	private static Map<UserImportField, List<String>> emptySamples() {
		EnumMap<UserImportField, List<String>> samples = new EnumMap<>(UserImportField.class);
		for (UserImportField field : UserImportField.values()) {
			samples.put(field, new ArrayList<>());
		}
		return samples;
	}

	private static void renderSamples(
			UserImportField field,
			CompiledImportTemplate template,
			List<CsvImportRow> rows,
			List<String> samples,
			List<UserImportIssue> issues) {
		for (CsvImportRow row : rows) {
			TemplateRenderResult result = ImportRowProcessor.renderField(template, row, field);
			if (result instanceof TemplateRenderResult.Rendered rendered) {
				samples.add(rendered.value());
			} else if (result instanceof TemplateRenderResult.Invalid invalid) {
				issues.add(issue(row, field, invalid.code()));
			} else {
				issues.add(issue(row, field, UserImportIssueCode.VALUE_TOO_LONG));
			}
		}
	}

	private static String template(UserImportMappings mappings, UserImportField field) {
		return switch (field) {
			case FULL_NAME -> mappings.fullNameTemplate();
			case EMAIL -> mappings.emailTemplate();
			case MANAGER_EMAIL -> mappings.managerEmailTemplate();
			case TEAM_NAME -> mappings.teamNameTemplate();
			case JOB_ROLE_NAME -> mappings.jobRoleNameTemplate();
			case SUPPLIER_NAME -> mappings.supplierNameTemplate();
			case IS_ADMIN -> throw new IllegalArgumentException("Administrator mapping is not a template");
		};
	}

	private static UserImportIssue issue(CsvImportRow row, UserImportField field, UserImportIssueCode code) {
		return new UserImportIssue(code, UserImportIssuePhase.ROW, row.recordNumber(), field, null, code.message());
	}
}

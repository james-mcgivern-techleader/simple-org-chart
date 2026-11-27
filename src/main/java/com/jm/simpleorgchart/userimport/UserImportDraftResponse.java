package com.jm.simpleorgchart.userimport;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportDraftResponse")
public record UserImportDraftResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@JsonIgnore String etag,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) FirstRow firstRow,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int parsedRowCount,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Column> columns,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportDraftSettings settings,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<UserImportField, List<String>> mappingSamples,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<MappingError> mappingErrors,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Set<UserImportField> clearedMappings) {

	public UserImportDraftResponse {
		Objects.requireNonNull(id, "Draft ID is required");
		Objects.requireNonNull(etag, "Draft ETag is required");
		Objects.requireNonNull(firstRow, "First row mode is required");
		if (parsedRowCount < 0) {
			throw new IllegalArgumentException("Parsed row count must not be negative");
		}
		columns = List.copyOf(Objects.requireNonNull(columns, "Columns are required"));
		Objects.requireNonNull(settings, "Draft settings are required");
		mappingSamples = copySamples(mappingSamples);
		mappingErrors = List.copyOf(Objects.requireNonNull(mappingErrors, "Mapping errors are required"));
		clearedMappings = Set.copyOf(Objects.requireNonNull(clearedMappings, "Cleared mappings are required"));
	}

	private static Map<UserImportField, List<String>> copySamples(Map<UserImportField, List<String>> samples) {
		Objects.requireNonNull(samples, "Mapping samples are required");
		EnumMap<UserImportField, List<String>> copied = new EnumMap<>(UserImportField.class);
		samples.forEach((field, values) -> copied.put(
				Objects.requireNonNull(field, "Mapping sample field is required"),
				List.copyOf(Objects.requireNonNull(values, "Mapping sample values are required"))));
		return Collections.unmodifiableMap(copied);
	}

	@Schema(name = "UserImportDraftColumn")
	public record Column(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1") int position,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String header,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String token,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> samples) {

		public Column {
			if (position <= 0) {
				throw new IllegalArgumentException("Column position must be positive");
			}
			Objects.requireNonNull(token, "Column token is required");
			samples = List.copyOf(Objects.requireNonNull(samples, "Column samples are required"));
		}
	}

	@Schema(name = "UserImportDraftMappingError")
	public record MappingError(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssueCode code,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssuePhase phase,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Long recordNumber,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UserImportField field,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String sourceHeader,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Integer sourceColumn,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message) {

		public MappingError {
			Objects.requireNonNull(code, "Issue code is required");
			Objects.requireNonNull(phase, "Issue phase is required");
			Objects.requireNonNull(message, "Issue message is required");
		}
	}
}

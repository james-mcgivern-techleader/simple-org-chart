package com.jm.simpleorgchart.userimport;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record UserImportDraftResponse(
		UUID id,
		@JsonIgnore String etag,
		FirstRow firstRow,
		int parsedRowCount,
		List<Column> columns,
		UserImportDraftSettings settings,
		Map<UserImportField, List<String>> mappingSamples,
		List<MappingError> mappingErrors,
		Set<UserImportField> clearedMappings) {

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

	public record Column(int position, String header, String token, List<String> samples) {

		public Column {
			if (position <= 0) {
				throw new IllegalArgumentException("Column position must be positive");
			}
			Objects.requireNonNull(token, "Column token is required");
			samples = List.copyOf(Objects.requireNonNull(samples, "Column samples are required"));
		}
	}

	public record MappingError(
			UserImportIssueCode code,
			UserImportIssuePhase phase,
			Long recordNumber,
			UserImportField field,
			String sourceHeader,
			Integer sourceColumn,
			String message) {

		public MappingError {
			Objects.requireNonNull(code, "Issue code is required");
			Objects.requireNonNull(phase, "Issue phase is required");
			Objects.requireNonNull(message, "Issue message is required");
		}
	}
}

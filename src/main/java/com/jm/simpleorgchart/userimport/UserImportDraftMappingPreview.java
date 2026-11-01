package com.jm.simpleorgchart.userimport;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record UserImportDraftMappingPreview(
		Map<UserImportField, List<String>> samples,
		List<UserImportIssue> issues) {

	public UserImportDraftMappingPreview {
		Objects.requireNonNull(samples, "Mapping samples are required");
		EnumMap<UserImportField, List<String>> copiedSamples = new EnumMap<>(UserImportField.class);
		samples.forEach((field, values) -> copiedSamples.put(
				Objects.requireNonNull(field, "Mapping sample field is required"),
				List.copyOf(Objects.requireNonNull(values, "Mapping sample values are required"))));
		samples = Collections.unmodifiableMap(copiedSamples);
		issues = List.copyOf(Objects.requireNonNull(issues, "Mapping issues are required"));
	}
}

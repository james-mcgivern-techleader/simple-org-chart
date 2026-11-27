package com.jm.simpleorgchart.userimport;

import java.util.Comparator;
import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportIssue")
public record UserImportIssue(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssueCode code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssuePhase phase,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Long recordNumber,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UserImportField field,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String sourceHeader,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Integer sourceColumn,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message) {

	public static final Comparator<UserImportIssue> ORDER = Comparator
			.comparing(UserImportIssue::phase)
			.thenComparing(UserImportIssue::recordNumber, Comparator.nullsFirst(Comparator.naturalOrder()))
			.thenComparing(UserImportIssue::field, Comparator.nullsFirst(Comparator.naturalOrder()))
			.thenComparing(UserImportIssue::code);

	public UserImportIssue {
		Objects.requireNonNull(code, "Issue code is required");
		Objects.requireNonNull(phase, "Issue phase is required");
		Objects.requireNonNull(message, "Issue message is required");
	}

	public UserImportIssue(
			UserImportIssueCode code,
			UserImportIssuePhase phase,
			Long recordNumber,
			UserImportField field,
			String sourceHeader,
			String message) {
		this(code, phase, recordNumber, field, sourceHeader, null, message);
	}
}

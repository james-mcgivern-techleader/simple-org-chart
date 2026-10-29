package com.jm.simpleorgchart.userimport;

import java.util.Comparator;
import java.util.Objects;

public record UserImportIssue(
		UserImportIssueCode code,
		UserImportIssuePhase phase,
		Long recordNumber,
		UserImportField field,
		String sourceHeader,
		Integer sourceColumn,
		String message) {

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

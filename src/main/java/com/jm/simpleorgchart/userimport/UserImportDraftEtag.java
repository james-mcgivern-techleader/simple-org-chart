package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record UserImportDraftEtag(UUID draftId, long version) {

	private static final String INVALID_MESSAGE = "Exactly one valid strong draft ETag is required";
	private static final Pattern VALUE = Pattern.compile(
			"\\\"draft:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}):(0|[1-9][0-9]*)\\\"");

	public UserImportDraftEtag {
		Objects.requireNonNull(draftId, "Draft ID is required");
		if (version < 0) {
			throw new IllegalArgumentException("Draft version must not be negative");
		}
	}

	public static String from(StoredUserImportDraft draft) {
		Objects.requireNonNull(draft, "Stored draft is required");
		return new UserImportDraftEtag(draft.id(), draft.version()).value();
	}

	public static UserImportDraftEtag parse(String value) {
		if (value == null) {
			throw invalid();
		}
		Matcher matcher = VALUE.matcher(value);
		if (!matcher.matches()) {
			throw invalid();
		}
		try {
			return new UserImportDraftEtag(UUID.fromString(matcher.group(1)), Long.parseLong(matcher.group(2)));
		} catch (IllegalArgumentException exception) {
			throw invalid();
		}
	}

	public String value() {
		return "\"draft:" + draftId + ':' + version + '"';
	}

	private static IllegalArgumentException invalid() {
		return new IllegalArgumentException(INVALID_MESSAGE);
	}
}

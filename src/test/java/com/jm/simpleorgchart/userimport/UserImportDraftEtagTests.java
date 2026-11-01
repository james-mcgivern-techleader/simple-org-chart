package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserImportDraftEtagTests {

	private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000022");

	@Test
	void bindsTheDraftIdentifierAndVersionInOneStrongQuotedValue() {
		StoredUserImportDraft original = draft(DRAFT_ID, 7);
		StoredUserImportDraft newer = draft(DRAFT_ID, 8);
		StoredUserImportDraft replacement = draft(
				UUID.fromString("00000000-0000-0000-0000-000000000033"), 7);

		String value = UserImportDraftEtag.from(original);

		assertThat(value).startsWith("\"").endsWith("\"").doesNotStartWith("W/");
		assertThat(UserImportDraftEtag.from(draft(DRAFT_ID, 7))).isEqualTo(value);
		assertThat(UserImportDraftEtag.from(newer)).isNotEqualTo(value);
		assertThat(UserImportDraftEtag.from(replacement)).isNotEqualTo(value);
		assertThat(UserImportDraftEtag.parse(value))
				.isEqualTo(new UserImportDraftEtag(DRAFT_ID, 7));
	}

	@Test
	void rejectsWeakWildcardMultipleAndMalformedEtags() {
		for (String invalid : List.of(
				"", "*", "W/\"draft:00000000-0000-0000-0000-000000000011:7\"",
				"\"draft:00000000-0000-0000-0000-000000000011:7\", \"other\"",
				"draft:00000000-0000-0000-0000-000000000011:7",
				"\"draft:not-a-uuid:7\"", "\"draft:00000000-0000-0000-0000-000000000011:-1\"",
				"\"draft:00000000-0000-0000-0000-000000000011:07\"",
				"\"preview:00000000-0000-0000-0000-000000000011:7\"")) {
			assertThatThrownBy(() -> UserImportDraftEtag.parse(invalid)).as(invalid)
					.isInstanceOf(IllegalArgumentException.class)
					.hasMessage("Exactly one valid strong draft ETag is required");
		}
		assertThatThrownBy(() -> UserImportDraftEtag.parse(null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Exactly one valid strong draft ETag is required");
	}

	private static StoredUserImportDraft draft(UUID id, long version) {
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of("Name"), 1, List.of(new CsvImportRow(2, List.of("Ada"))));
		return new StoredUserImportDraft(id, ACTOR_ID, source, UserImportDraftSettings.blank(), version);
	}
}

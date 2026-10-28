package com.jm.simpleorgchart.userimport;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.List;

import org.junit.jupiter.api.Test;

class CsvImportParserTests {

	private final CsvImportParser parser = new CsvImportParser();

	@Test
	void rejectsAnEmptyFileBecauseItHasNoHeader() {
		assertThat(rejected(parser.parse(new byte[0])))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.EMPTY_FILE);
	}

	@Test
	void rejectsABlankHeader() {
		assertThat(rejected(parser.parse(utf8("\nAda\n"))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.BLANK_HEADER);
	}

	@Test
	void rejectsAHeaderOnlyFile() {
		assertThat(rejected(parser.parse(utf8("Name,Email\n"))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.NO_DATA_ROWS);
	}

	@Test
	void acceptsStrictUtf8WithOneOptionalBom() {
		byte[] body = utf8("Name\nAda\n");
		byte[] bomPrefixed = new byte[body.length + 3];
		bomPrefixed[0] = (byte) 0xEF;
		bomPrefixed[1] = (byte) 0xBB;
		bomPrefixed[2] = (byte) 0xBF;
		System.arraycopy(body, 0, bomPrefixed, 3, body.length);

		assertThat(parsed(parser.parse(bomPrefixed)).headers()).containsExactly("Name");
	}

	@Test
	void rejectsMalformedUtf8AndUtf16Bom() {
		assertThat(rejected(parser.parse(new byte[] { 'N', (byte) 0xC3, '(' })))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.INVALID_UTF8);
		assertThat(rejected(parser.parse(new byte[] { (byte) 0xFF, (byte) 0xFE, 'N', 0 })))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.INVALID_UTF8);
	}

	@Test
	void acceptsExactlyFiveMillionStructurallyValidBytes() {
		String value = "x".repeat(4_999_997);
		byte[] csv = utf8("a\n" + value + "\n");

		assertThat(csv).hasSize(5_000_000);
		assertThat(parsed(parser.parse(csv)).rows()).singleElement()
				.extracting(CsvImportRow::values).isEqualTo(List.of(value));
	}

	@Test
	void rejectsFiveMillionAndOneBytesBeforeParsing() {
		byte[] csv = new byte[5_000_001];

		assertThat(rejected(parser.parse(csv)))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.FILE_TOO_LARGE);
	}

	@Test
	void usesCommaRatherThanDetectingAnotherDelimiter() {
		ParsedCsv csv = parsed(parser.parse(utf8("Name;Email\nAda;ada@example.com\n")));

		assertThat(csv.headers()).containsExactly("Name;Email");
		assertThat(csv.rows()).singleElement().extracting(CsvImportRow::values)
				.isEqualTo(List.of("Ada;ada@example.com"));
	}

	@Test
	void parsesQuotedCommasEscapedQuotesAndBothLineEndings() {
		ParsedCsv csv = parsed(parser.parse(utf8("Name,Note\r\n\"Ada, Lovelace\",\"said \"\"hello\"\"\"\n")));

		assertThat(csv.rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(2);
			assertThat(row.values()).containsExactly("Ada, Lovelace", "said \"hello\"");
		});
	}

	@Test
	void countsQuotedNewlinesAsOneLogicalRecord() {
		CsvParsingResult result = parser.parse(utf8("Name,Email\r\n\"Ada\r\nLovelace\",ada@example.com\r\n"));
		ParsedCsv csv = parsed(result);
		assertThat(csv.rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(2);
			assertThat(row.values()).containsExactly("Ada\r\nLovelace", "ada@example.com");
		});
	}

	@Test
	void rejectsMalformedQuotingAndTrailingDataAfterAQuotedField() {
		assertThat(rejected(parser.parse(utf8("Name\n\"Ada\n"))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.MALFORMED_CSV);
		assertThat(rejected(parser.parse(utf8("Name\n\"Ada\" trailing\n"))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.MALFORMED_CSV);
	}

	@Test
	void acceptsExactlyOneThousandDataRecords() {
		assertThat(parsed(parser.parse(csvWithDataRows(1_000))).rows()).hasSize(1_000);
	}

	@Test
	void rejectsTheThousandAndFirstDataRecordInsteadOfTruncating() {
		assertThat(rejected(parser.parse(csvWithDataRows(1_001))))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.TOO_MANY_ROWS);
	}

	@Test
	void normalizesHeadersAndRejectsBlankOrDuplicateNormalizedNames() {
		assertThat(parsed(parser.parse(utf8("  Name  , Email\nAda,ada@example.com\n"))).headers())
				.containsExactly("Name", "Email");
		assertThat(rejected(parser.parse(utf8("Name,  \nAda,ada@example.com\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.BLANK_HEADER);
		assertThat(rejected(parser.parse(utf8("Email, email \nfirst,second\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.DUPLICATE_HEADER);
	}

	@Test
	void rejectsNonAsciiHeadersThatJavaTreatsAsCaseInsensitiveDuplicates() {
		assertThat(rejected(parser.parse(utf8("İ,i\nfirst,second\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.DUPLICATE_HEADER);
		assertThat(rejected(parser.parse(utf8("Σ,ς\nfirst,second\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.DUPLICATE_HEADER);
	}

	@Test
	void retainsBlankLinesAndRejectsShortAndLongRows() {
		assertThat(rejected(parser.parse(utf8("Name,Email\n\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT);
		assertThat(rejected(parser.parse(utf8("Name,Email\nAda\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT);
		assertThat(rejected(parser.parse(utf8("Name,Email\nAda,ada@example.com,extra\n"))))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT);
	}

	private static byte[] utf8(String value) {
		return value.getBytes(UTF_8);
	}

	private static byte[] csvWithDataRows(int dataRowCount) {
		StringBuilder csv = new StringBuilder("Name\n");
		for (int index = 0; index < dataRowCount; index++) {
			csv.append("User ").append(index).append('\n');
		}
		return utf8(csv.toString());
	}

	private static ParsedCsv parsed(CsvParsingResult result) {
		if (result instanceof CsvParsingResult.Parsed parsed) {
			return parsed.csv();
		}
		fail("Expected parsed CSV but got rejection: " + result);
		throw new AssertionError("unreachable");
	}

	private static List<UserImportIssue> rejected(CsvParsingResult result) {
		if (result instanceof CsvParsingResult.Rejected rejected) {
			return rejected.issues();
		}
		fail("Expected CSV rejection but got parsed CSV: " + result);
		throw new AssertionError("unreachable");
	}
}

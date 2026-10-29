package com.jm.simpleorgchart.userimport;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvImportParserTests {

	private final CsvImportParser parser = new CsvImportParser();

	@Test
	void dataModeTreatsTheFirstRecordAsDataAndDerivesItsWidth() {
		ParsedImportSource source = parsed(parser.parse(utf8("Ada,ada@example.com\nGrace,grace@example.com\n"), FirstRow.DATA));
		assertThat(source.firstRow()).isEqualTo(FirstRow.DATA);
		assertThat(source.headers()).isEmpty();
		assertThat(source.columnCount()).isEqualTo(2);
		assertThat(source.rows()).extracting(CsvImportRow::recordNumber).containsExactly(1L, 2L);
	}

	@Test
	void headerModeRetainsCurrentHeaderAndRecordNumbering() {
		ParsedImportSource source = parsed(parser.parse(utf8("Name,Email\nAda,ada@example.com\n"), FirstRow.HEADER));
		assertThat(source.headers()).containsExactly("Name", "Email");
		assertThat(source.rows()).singleElement().extracting(CsvImportRow::recordNumber).isEqualTo(2L);
	}

	@Test
	void rejectsAnEmptyFileInEitherFirstRowMode() {
		assertThat(rejected(parser.parse(new byte[0], FirstRow.HEADER)))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.EMPTY_FILE);
		assertThat(rejected(parser.parse(new byte[0], FirstRow.DATA)))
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
		assertThat(rejected(parser.parse(utf8("Name,Email\n"), FirstRow.HEADER)))
				.extracting(UserImportIssue::code)
				.containsExactly(UserImportIssueCode.NO_DATA_ROWS);
	}

	@Test
	void dataModeAcceptsAOneRecordFile() {
		ParsedImportSource source = parsed(parser.parse(utf8("Ada,ada@example.com\n"), FirstRow.DATA));

		assertThat(source.columnCount()).isEqualTo(2);
		assertThat(source.rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(1L);
			assertThat(row.values()).containsExactly("Ada", "ada@example.com");
		});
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
		ParsedImportSource csv = parsed(parser.parse(utf8("Name;Email\nAda;ada@example.com\n")));

		assertThat(csv.headers()).containsExactly("Name;Email");
		assertThat(csv.rows()).singleElement().extracting(CsvImportRow::values)
				.isEqualTo(List.of("Ada;ada@example.com"));
	}

	@Test
	void parsesQuotedCommasEscapedQuotesAndBothLineEndings() {
		ParsedImportSource csv = parsed(parser.parse(utf8("Name,Note\r\n\"Ada, Lovelace\",\"said \"\"hello\"\"\"\n")));

		assertThat(csv.rows()).singleElement().satisfies(row -> {
			assertThat(row.recordNumber()).isEqualTo(2);
			assertThat(row.values()).containsExactly("Ada, Lovelace", "said \"hello\"");
		});
	}

	@Test
	void countsQuotedNewlinesAsOneLogicalRecord() {
		CsvParsingResult result = parser.parse(utf8("Name,Email\r\n\"Ada\r\nLovelace\",ada@example.com\r\n"));
		ParsedImportSource csv = parsed(result);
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
	void dataModeCountsTheFirstRecordTowardsTheOneThousandRecordLimit() {
		assertThat(parsed(parser.parse(csvWithRecords(1_000), FirstRow.DATA)).rows()).hasSize(1_000);
		assertThat(rejected(parser.parse(csvWithRecords(1_001), FirstRow.DATA)))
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
		assertThat(parsed(parser.parse(utf8("  , email \n"), FirstRow.DATA)).rows())
				.singleElement().extracting(CsvImportRow::values).isEqualTo(List.of("  ", " email "));
		assertThat(parsed(parser.parse(utf8("Email, email \n"), FirstRow.DATA)).rows())
				.singleElement().extracting(CsvImportRow::values).isEqualTo(List.of("Email", " email "));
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
		assertThat(rejected(parser.parse(utf8("Ada,ada@example.com\nGrace\n"), FirstRow.DATA)))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT);
		assertThat(rejected(parser.parse(utf8("Ada,ada@example.com\nGrace,grace@example.com,extra\n"), FirstRow.DATA)))
				.extracting(UserImportIssue::code).containsExactly(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT);
	}

	@Test
	void parsedSourceCollectionsAreImmutableDefensiveCopies() {
		List<String> headers = new ArrayList<>(List.of("Name"));
		List<CsvImportRow> rows = new ArrayList<>(List.of(new CsvImportRow(2L, List.of("Ada"))));
		ParsedImportSource source = new ParsedImportSource(FirstRow.HEADER, headers, 1, rows);

		headers.clear();
		rows.clear();

		assertThat(source.headers()).containsExactly("Name");
		assertThat(source.rows()).singleElement().extracting(CsvImportRow::values).isEqualTo(List.of("Ada"));
		assertThatThrownBy(() -> source.headers().add("Email")).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> source.rows().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsANullFirstRowMode() {
		assertThatNullPointerException()
				.isThrownBy(() -> parser.parse(utf8("Name\nAda\n"), null))
				.withMessage("First row mode is required");
	}

	@Test
	void legacyParserOverloadDefaultsToHeaderMode() {
		ParsedImportSource source = parsed(parser.parse(utf8("Name\nAda\n")));

		assertThat(source.firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(source.headers()).containsExactly("Name");
		assertThat(source.rows()).singleElement().extracting(CsvImportRow::recordNumber).isEqualTo(2L);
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

	private static byte[] csvWithRecords(int recordCount) {
		StringBuilder csv = new StringBuilder();
		for (int index = 0; index < recordCount; index++) {
			csv.append("User ").append(index).append('\n');
		}
		return utf8(csv.toString());
	}

	private static ParsedImportSource parsed(CsvParsingResult result) {
		if (result instanceof CsvParsingResult.Parsed parsed) {
			return parsed.source();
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

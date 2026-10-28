package com.jm.simpleorgchart.userimport;

import static java.nio.charset.CodingErrorAction.REPORT;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;

final class CsvImportParser {

	private static final int MAX_BYTES = 5_000_000;
	private static final int MAX_DATA_ROWS = 1_000;
	private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder()
			.setDelimiter(',')
			.setQuote('"')
			.setIgnoreEmptyLines(false)
			.setAllowMissingColumnNames(false)
			.setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
			.setLenientEof(false)
			.setTrailingData(false)
			.get();

	CsvParsingResult parse(byte[] csvBytes) {
		Objects.requireNonNull(csvBytes, "CSV bytes are required");
		if (csvBytes.length > MAX_BYTES) {
			return rejected(UserImportIssueCode.FILE_TOO_LARGE);
		}

		String source;
		try {
			source = decodeUtf8(csvBytes);
		} catch (CharacterCodingException exception) {
			return rejected(UserImportIssueCode.INVALID_UTF8);
		}

		try (CSVParser parser = CSVParser.parse(new StringReader(source), FORMAT)) {
			Iterator<CSVRecord> records = parser.iterator();
			if (!records.hasNext()) {
				return rejected(UserImportIssueCode.EMPTY_FILE);
			}

			CSVRecord headerRecord = records.next();
			List<String> headers = normalizedHeaders(headerRecord);
			if (headers == null) {
				return rejected(UserImportIssueCode.BLANK_HEADER, headerRecord.getRecordNumber());
			}
			if (hasDuplicateIgnoringCase(headers)) {
				return rejected(UserImportIssueCode.DUPLICATE_HEADER, headerRecord.getRecordNumber());
			}

			List<CsvImportRow> rows = new ArrayList<>();
			while (records.hasNext()) {
				CSVRecord record = records.next();
				if (rows.size() == MAX_DATA_ROWS) {
					return rejected(UserImportIssueCode.TOO_MANY_ROWS, record.getRecordNumber());
				}
				if (record.size() != headers.size()) {
					return rejected(UserImportIssueCode.INCONSISTENT_COLUMN_COUNT, record.getRecordNumber());
				}
				rows.add(new CsvImportRow(record.getRecordNumber(), record.toList()));
			}

			if (rows.isEmpty()) {
				return rejected(UserImportIssueCode.NO_DATA_ROWS);
			}
			return new CsvParsingResult.Parsed(new ParsedCsv(headers, rows));
		} catch (IOException | UncheckedIOException | IllegalArgumentException exception) {
			return rejected(UserImportIssueCode.MALFORMED_CSV);
		}
	}

	private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
		if (hasUtf16Or32Bom(bytes)) {
			throw new CharacterCodingException();
		}
		int offset = hasUtf8Bom(bytes) ? 3 : 0;
		return StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(REPORT)
				.onUnmappableCharacter(REPORT)
				.decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
				.toString();
	}

	private static boolean hasUtf8Bom(byte[] bytes) {
		return bytes.length >= 3
				&& (bytes[0] & 0xFF) == 0xEF
				&& (bytes[1] & 0xFF) == 0xBB
				&& (bytes[2] & 0xFF) == 0xBF;
	}

	private static boolean hasUtf16Or32Bom(byte[] bytes) {
		return bytes.length >= 2 && (((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE)
				|| ((bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF))
				|| bytes.length >= 4 && (((bytes[0] & 0xFF) == 0x00 && (bytes[1] & 0xFF) == 0x00
						&& (bytes[2] & 0xFF) == 0xFE && (bytes[3] & 0xFF) == 0xFF)
						|| ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE
								&& (bytes[2] & 0xFF) == 0x00 && (bytes[3] & 0xFF) == 0x00));
	}

	private static List<String> normalizedHeaders(CSVRecord headerRecord) {
		List<String> headers = new ArrayList<>(headerRecord.size());
		for (String header : headerRecord) {
			String normalized = header.strip();
			if (normalized.isEmpty()) {
				return null;
			}
			headers.add(normalized);
		}
		return headers;
	}

	private static boolean hasDuplicateIgnoringCase(List<String> headers) {
		Set<String> normalizedHeaders = new HashSet<>();
		for (String header : headers) {
			if (!normalizedHeaders.add(header.toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	private static CsvParsingResult.Rejected rejected(UserImportIssueCode code) {
		return rejected(code, null);
	}

	private static CsvParsingResult.Rejected rejected(UserImportIssueCode code, Long recordNumber) {
		return new CsvParsingResult.Rejected(List.of(new UserImportIssue(code, UserImportIssuePhase.FILE, recordNumber,
				null, null, code.message())));
	}
}

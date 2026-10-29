package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

record ParsedImportSource(FirstRow firstRow, List<String> headers, int columnCount, List<CsvImportRow> rows) {

	ParsedImportSource {
		Objects.requireNonNull(firstRow, "First row mode is required");
		headers = List.copyOf(headers);
		rows = List.copyOf(rows);
		if (columnCount <= 0) {
			throw new IllegalArgumentException("Column count must be positive");
		}
		if (firstRow == FirstRow.HEADER) {
			validateHeaders(headers, columnCount);
		} else if (!headers.isEmpty()) {
			throw new IllegalArgumentException("Data mode must not contain headers");
		}
		if (rows.stream().anyMatch(row -> row.values().size() != columnCount)) {
			throw new IllegalArgumentException("Every row must match the column count");
		}
	}

	private static void validateHeaders(List<String> headers, int columnCount) {
		if (headers.size() != columnCount) {
			throw new IllegalArgumentException("Header count must match the column count");
		}
		Set<String> uniqueHeaders = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (String header : headers) {
			if (header.isEmpty() || !header.equals(header.strip())) {
				throw new IllegalArgumentException("Headers must be normalized and nonblank");
			}
			if (!uniqueHeaders.add(header)) {
				throw new IllegalArgumentException("Headers must be unique ignoring case");
			}
		}
	}
}

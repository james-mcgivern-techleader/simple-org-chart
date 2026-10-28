package com.jm.simpleorgchart.userimport;

import java.util.List;

record ParsedCsv(List<String> headers, List<CsvImportRow> rows) {

	ParsedCsv {
		headers = List.copyOf(headers);
		rows = List.copyOf(rows);
	}
}

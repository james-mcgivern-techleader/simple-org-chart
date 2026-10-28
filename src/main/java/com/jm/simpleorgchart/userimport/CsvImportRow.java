package com.jm.simpleorgchart.userimport;

import java.util.List;

record CsvImportRow(long recordNumber, List<String> values) {

	CsvImportRow {
		values = List.copyOf(values);
	}
}

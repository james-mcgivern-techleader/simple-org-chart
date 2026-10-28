package com.jm.simpleorgchart.userimport;

import java.util.List;

sealed interface CsvParsingResult permits CsvParsingResult.Parsed, CsvParsingResult.Rejected {

	record Parsed(ParsedCsv csv) implements CsvParsingResult {
	}

	record Rejected(List<UserImportIssue> issues) implements CsvParsingResult {

		public Rejected {
			issues = List.copyOf(issues);
		}
	}
}

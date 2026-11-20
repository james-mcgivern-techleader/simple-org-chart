package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Independently checks every tabular text cell against the corresponding structured fact. */
final class McpTextAssertions {
	private static final JsonMapper JSON = new JsonMapper();
	private static final List<String> COLUMNS = List.of("id", "fullName", "email", "supplierName",
			"team.id", "team.name", "team.colour", "jobRole.id", "jobRole.name",
			"manager.id", "manager.fullName", "manager.email", "directReportCount");

	private McpTextAssertions() { }

	static void assertEquivalent(JsonNode text, JsonNode structured) {
		// Normalize Java LongNode versus wire IntNode before comparing JSON number values.
		JsonNode facts = JSON.readTree(structured.toString());
		if (!text.has("columns")) {
			assertThat(text).isEqualTo(facts);
			return;
		}
		assertThat(text.get("columns")).isEqualTo(JSON.valueToTree(COLUMNS));
		assertThat(text.path("format").asString()).isEqualTo("csv");
		assertThat(text.size()).isEqualTo(facts.size() + 2 + (text.has("nullCells") ? 1 : 0));
		for (String field : facts.propertyNames()) {
			if (!field.equals("items")) assertThat(text.get(field)).as(field).isEqualTo(facts.get(field));
		}
		try (CSVParser csv = CSVParser.parse(text.get("items").asString(), CSVFormat.DEFAULT)) {
			var rows = csv.getRecords();
			assertThat(rows).hasSize(facts.get("items").size());
			int nullCount = 0;
			for (int row = 0; row < rows.size(); row++) {
				assertThat(rows.get(row).size()).isEqualTo(COLUMNS.size());
				for (int column = 0; column < COLUMNS.size(); column++) {
					JsonNode expected = facts.get("items").get(row).at("/" + COLUMNS.get(column).replace('.', '/'));
					boolean absent = expected.isMissingNode() || expected.isNull();
					assertThat(rows.get(row).get(column)).as("row %d column %s", row, COLUMNS.get(column))
							.isEqualTo(absent ? "" : expected.asString());
					if (absent) {
						nullCount++;
						assertThat(text.get("nullCells")).contains(JSON.valueToTree(List.of(row, column)));
					}
				}
			}
			assertThat(text.has("nullCells") ? text.get("nullCells").size() : 0).isEqualTo(nullCount);
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}
}

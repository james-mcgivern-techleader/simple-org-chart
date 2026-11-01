package com.jm.simpleorgchart.userimport;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class UserImportDraftResponseFactory {

	private static final int SAMPLE_LIMIT = 5;

	public UserImportDraftResponse create(UserImportDraftView view) {
		StoredUserImportDraft draft = view.draft();
		ParsedImportSource source = draft.source();
		return new UserImportDraftResponse(
				draft.id(),
				UserImportDraftEtag.from(draft),
				source.firstRow(),
				source.rows().size(),
				columns(source),
				draft.settings(),
				view.mappingPreview().samples(),
				view.mappingPreview().issues().stream()
						.map(UserImportDraftResponseFactory::mappingError)
						.toList(),
				view.clearedMappings());
	}

	private static List<UserImportDraftResponse.Column> columns(ParsedImportSource source) {
		List<UserImportDraftResponse.Column> columns = new ArrayList<>(source.columnCount());
		for (int index = 0; index < source.columnCount(); index++) {
			int position = index + 1;
			String header = source.firstRow() == FirstRow.HEADER ? source.headers().get(index) : null;
			String token = token(header, position);
			int columnIndex = index;
			List<String> samples = source.rows().stream()
					.limit(SAMPLE_LIMIT)
					.map(row -> row.values().get(columnIndex))
					.toList();
			columns.add(new UserImportDraftResponse.Column(position, header, token, samples));
		}
		return List.copyOf(columns);
	}

	private static String token(String header, int position) {
		if (header == null
				|| header.indexOf('{') >= 0
				|| header.indexOf('}') >= 0
				|| header.length() + 2 > ImportTemplateCompiler.MAX_TEMPLATE_CODE_UNITS) {
			return "#{" + position + '}';
		}
		return '{' + header + '}';
	}

	private static UserImportDraftResponse.MappingError mappingError(UserImportIssue issue) {
		return new UserImportDraftResponse.MappingError(
				issue.code(),
				issue.phase(),
				issue.recordNumber(),
				issue.field(),
				issue.sourceHeader(),
				issue.sourceColumn(),
				issue.message());
	}
}

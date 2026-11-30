package com.jm.simpleorgchart.directory;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class DirectorySearchDocumentRepository {
	private final NamedParameterJdbcTemplate jdbc;
	public DirectorySearchDocumentRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

	public DirectorySearchDocument.Page search(DirectorySearchDocument.Scope scope, DirectorySearchQuery query) {
		var statement = statement(scope, query);
		return jdbc.query(statement.sql(), statement.parameters(), rs -> {
			var items = new java.util.ArrayList<DirectorySearchDocument>(); long total = 0;
			while (rs.next()) {
				total = rs.getLong("total"); UUID id = rs.getObject("person_id", UUID.class);
				if (id != null) items.add(new DirectorySearchDocument(id, rs.getDouble("rank"), rs.getString("snippet")));
			}
			return new DirectorySearchDocument.Page(items, total);
		});
	}
	static SearchStatement statement(DirectorySearchDocument.Scope scope, DirectorySearchQuery query) {
		Objects.requireNonNull(scope); Objects.requireNonNull(query);
		// Identifiers come exclusively from the closed enum; every request value is bound.
		String selectedScope = scope == DirectorySearchDocument.Scope.DIRECTORY ? "DIRECTORY" : "ADMIN";
		String column = scope == DirectorySearchDocument.Scope.DIRECTORY ? "directory" : "admin";
		var params = new java.util.HashMap<String,Object>();
		params.put("query",query.candidateQuery()); params.put("size",query.size()); params.put("offset",query.offset());
		String sql;
		if (query.terms().isEmpty()) {
			sql = "WITH page AS (SELECT person_id,display_name_folded,left(" + column + "_text,240) AS snippet "
				+ "FROM directory_person_search ORDER BY display_name_folded,person_id LIMIT :size OFFSET :offset) "
				+ "SELECT page.person_id,0.0 AS rank,page.snippet,totals.total FROM (SELECT count(*) AS total FROM directory_person_search) totals "
				+ "LEFT JOIN page ON TRUE ORDER BY page.display_name_folded,page.person_id";
		} else {
			var mask = new java.util.ArrayList<String>();
			for (int i=0; i<query.terms().size(); i++) {
				params.put("term"+i,query.terms().get(i));
				mask.add("CASE WHEN document @@ to_tsquery('simple',:term"+i+") THEN " + (1 << i) + " ELSE 0 END");
			}
			params.put("allTerms",(1 << query.terms().size())-1);
			// A term may match any chunk, but every term must match this person in the same scope.
			sql = "WITH hits AS MATERIALIZED (SELECT person_id,sum(ts_rank_cd(document,to_tsquery('simple',:query))::numeric)::double precision AS rank "
				+ "FROM directory_person_search_chunk WHERE scope='" + selectedScope + "' AND document @@ to_tsquery('simple',:query) "
				+ "GROUP BY person_id HAVING bit_or(" + String.join(" + ",mask) + ")=:allTerms), "
				+ "page AS (SELECT hits.person_id,hits.rank,d.display_name_folded FROM hits JOIN directory_person_search d USING(person_id) "
				+ "ORDER BY rank DESC,display_name_folded,person_id LIMIT :size OFFSET :offset) "
				+ "SELECT page.person_id,page.rank,selected.snippet,totals.total FROM (SELECT count(*) AS total FROM hits) totals "
				+ "LEFT JOIN page ON TRUE LEFT JOIN LATERAL (SELECT ts_headline('simple',source_text,to_tsquery('simple',:query), "
				+ "'StartSel=, StopSel=, MaxWords=25, MinWords=10, MaxFragments=1') AS snippet FROM directory_person_search_chunk "
				+ "WHERE person_id=page.person_id AND scope='" + selectedScope + "' AND document @@ to_tsquery('simple',:query) "
				+ "ORDER BY ts_rank_cd(document,to_tsquery('simple',:query)) DESC,chunk_number LIMIT 1) selected ON TRUE "
				+ "ORDER BY page.rank DESC,page.display_name_folded,page.person_id";
		}
		return new SearchStatement(sql, params);
	}
	record SearchStatement(String sql, Map<String,Object> parameters) { }
}

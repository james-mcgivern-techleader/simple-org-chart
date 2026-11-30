package com.jm.simpleorgchart.directory;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.personprofile.ProfileLinkType;

/** SQL-only employee projection. It deliberately does not load User or UserResponse and then redact it. */
@Repository
@Transactional(readOnly = true)
public class DirectoryRepositoryImpl implements DirectoryRepository {
	private static final String ELIGIBLE = "u.position_id IS NOT NULL AND u.onboarding_state IN ('COMPLETE','PROFILE_PENDING')";
	private static final String ELIGIBLE_SELECTED = "selected.position_id IS NOT NULL AND selected.onboarding_state IN ('COMPLETE','PROFILE_PENDING')";
	private static final String SUMMARY_COLUMNS = "u.id AS person_id,p.id AS position_id,u.full_name,"
			+ "CASE WHEN preferred_visibility.id IS NULL THEN pp.preferred_name END AS preferred_name,"
			+ "jr.name AS job_role,t.name AS team,EXISTS (SELECT 1 FROM person_photo photo "
            + "JOIN profile_field_definition photo_definition ON photo_definition.stable_key='photo' AND photo_definition.active "
            + "WHERE photo.person_id=u.id AND NOT EXISTS (SELECT 1 FROM person_field_visibility photo_visibility "
            + "WHERE photo_visibility.person_id=u.id AND photo_visibility.field_definition_id=photo_definition.id)) AS has_photo";
	private static final String PREFERRED_VISIBILITY_JOIN = " LEFT JOIN person_field_visibility preferred_visibility ON preferred_visibility.person_id=u.id "
			+ "AND preferred_visibility.field_definition_id='00000000-0000-0000-0000-000000000002' ";
	private static final String SUMMARY_JOINS = " FROM app_user u JOIN org_position p ON p.id=u.position_id "
			+ "JOIN job_role jr ON jr.id=p.job_role_id LEFT JOIN team t ON t.id=p.team_id "
			+ "LEFT JOIN person_profile pp ON pp.person_id=u.id " + PREFERRED_VISIBILITY_JOIN;
	private final NamedParameterJdbcTemplate jdbc;

	public DirectoryRepositoryImpl(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

	@Override
	public Optional<DirectoryPersonDetail> get(UUID personId) {
		Optional<DirectoryPersonSummary> summary = summary(personId);
		if (summary.isEmpty()) return Optional.empty();
		DirectoryRelationshipPage chain = managerChain(personId, 1_000);
		return Optional.of(new DirectoryPersonDetail(summary.get(), fields(personId), preview(chain),
				directReports(personId, new DirectoryPageRequest("", 0, 10)), peers(personId, new DirectoryPageRequest("", 0, 10))));
	}

	@Override
	public DirectoryRelationshipPage search(DirectoryPageRequest request) {
		DirectorySearchQuery query = request.searchQuery();
		Map<String, Object> parameters = new HashMap<>();
		parameters.put("offset", request.offset()); parameters.put("size", request.size());
		String sql;
		if (query.terms().isEmpty()) {
			sql = "WITH eligible AS MATERIALIZED (SELECT u.id FROM app_user u WHERE " + ELIGIBLE + "), "
				+ "page AS (SELECT d.person_id,d.display_name_folded,0.0::double precision AS rank,left(d.directory_text,240) AS snippet "
				+ "FROM directory_person_search d JOIN eligible e ON e.id=d.person_id ORDER BY d.display_name_folded,d.person_id LIMIT :size OFFSET :offset) "
				+ "SELECT " + SUMMARY_COLUMNS + ",page.snippet,totals.total FROM (SELECT count(*) AS total FROM eligible) totals "
				+ "LEFT JOIN page ON TRUE LEFT JOIN app_user u ON u.id=page.person_id LEFT JOIN org_position p ON p.id=u.position_id "
				+ "LEFT JOIN job_role jr ON jr.id=p.job_role_id LEFT JOIN team t ON t.id=p.team_id LEFT JOIN person_profile pp ON pp.person_id=u.id " + PREFERRED_VISIBILITY_JOIN
				+ "ORDER BY page.display_name_folded,page.person_id";
		} else {
			parameters.put("query", query.candidateQuery());
			var mask = new ArrayList<String>();
			for (int index = 0; index < query.terms().size(); index++) {
				parameters.put("term" + index, query.terms().get(index));
				mask.add("CASE WHEN document @@ to_tsquery('simple',:term" + index + ") THEN " + (1 << index) + " ELSE 0 END");
			}
			parameters.put("allTerms", (1 << query.terms().size()) - 1);
			sql = "WITH eligible AS MATERIALIZED (SELECT u.id FROM app_user u WHERE " + ELIGIBLE + "), "
				+ "hits AS MATERIALIZED (SELECT c.person_id,sum(ts_rank_cd(c.document,to_tsquery('simple',:query))::numeric)::double precision AS rank "
				+ "FROM directory_person_search_chunk c JOIN eligible e ON e.id=c.person_id WHERE c.scope='DIRECTORY' "
				+ "AND c.document @@ to_tsquery('simple',:query) GROUP BY c.person_id HAVING bit_or(" + String.join(" + ", mask) + ")=:allTerms), "
				+ "page AS (SELECT h.person_id,h.rank,d.display_name_folded FROM hits h JOIN directory_person_search d ON d.person_id=h.person_id "
				+ "ORDER BY h.rank DESC,d.display_name_folded,d.person_id LIMIT :size OFFSET :offset) "
				+ "SELECT " + SUMMARY_COLUMNS + ",snippet.snippet,totals.total FROM (SELECT count(*) AS total FROM hits) totals "
				+ "LEFT JOIN page ON TRUE LEFT JOIN app_user u ON u.id=page.person_id LEFT JOIN org_position p ON p.id=u.position_id "
				+ "LEFT JOIN job_role jr ON jr.id=p.job_role_id LEFT JOIN team t ON t.id=p.team_id LEFT JOIN person_profile pp ON pp.person_id=u.id " + PREFERRED_VISIBILITY_JOIN
				+ "LEFT JOIN LATERAL (SELECT ts_headline('simple',c.source_text,to_tsquery('simple',:query),"
				+ "'StartSel=, StopSel=, MaxWords=25, MinWords=10, MaxFragments=1') AS snippet FROM directory_person_search_chunk c "
				+ "WHERE c.person_id=page.person_id AND c.scope='DIRECTORY' AND c.document @@ to_tsquery('simple',:query) "
				+ "ORDER BY ts_rank_cd(c.document,to_tsquery('simple',:query)) DESC,c.chunk_number LIMIT 1) snippet ON TRUE "
				+ "ORDER BY page.rank DESC,page.display_name_folded,page.person_id";
		}
		return page(jdbc.queryForList(sql, parameters));
	}

	@Override
	public DirectoryRelationshipPage directReports(UUID personId, DirectoryPageRequest request) {
		String predicate = "p.manager_position_id=(SELECT selected.position_id FROM app_user selected WHERE selected.id=:personId AND " + ELIGIBLE_SELECTED + ")";
		return related(predicate, Map.of("personId", personId), request, null);
	}

	@Override
	public DirectoryRelationshipPage peers(UUID personId, DirectoryPageRequest request) {
		String predicate = "p.team_id=(SELECT selected_position.team_id FROM app_user selected JOIN org_position selected_position ON selected_position.id=selected.position_id WHERE selected.id=:personId AND " + ELIGIBLE_SELECTED + ") AND u.id<>:personId";
		return related(predicate, Map.of("personId", personId), request, null);
	}

	@Override
	public DirectoryRelationshipPage managerChain(UUID personId, int maximumPeople) {
		if (maximumPeople < 1 || maximumPeople > 1_000) throw new IllegalArgumentException("Invalid manager-chain bound");
		String sql = """
			WITH RECURSIVE chain(person_id,position_id,manager_position_id,depth,path,cycle_detected) AS (
				SELECT u.id,p.id,p.manager_position_id,0,ARRAY[p.id],false
				FROM app_user u JOIN org_position p ON p.id=u.position_id
				WHERE u.id=:personId AND %s
				UNION ALL
				SELECT u.id,p.id,p.manager_position_id,c.depth+1,c.path || p.id,p.id=ANY(c.path)
				FROM chain c JOIN org_position p ON p.id=c.manager_position_id JOIN app_user u ON u.position_id=p.id
				WHERE c.depth<:limit AND NOT c.cycle_detected AND %s
			)
			SELECT %s,c.depth,c.cycle_detected FROM chain c JOIN app_user u ON u.id=c.person_id
			JOIN org_position p ON p.id=c.position_id JOIN job_role jr ON jr.id=p.job_role_id
			LEFT JOIN team t ON t.id=p.team_id LEFT JOIN person_profile pp ON pp.person_id=u.id %s
			WHERE c.depth>0 ORDER BY c.depth
			""".formatted(ELIGIBLE, ELIGIBLE, SUMMARY_COLUMNS, PREFERRED_VISIBILITY_JOIN);
		// Read one sentinel ancestor so a corrupt/oversized chain cannot masquerade as a complete 1,000-row chain.
		List<Map<String,Object>> rows = jdbc.queryForList(sql, Map.of("personId", personId, "limit", maximumPeople + 1));
		if (rows.stream().anyMatch(row -> Boolean.TRUE.equals(row.get("cycle_detected")))) return empty();
		List<DirectoryPersonSummary> people = rows.stream().map(this::summary).toList();
		if (people.size() > maximumPeople) return empty();
		return new DirectoryRelationshipPage(people, people.size());
	}

	private DirectoryRelationshipPage related(String predicate, Map<String,Object> supplied, DirectoryPageRequest request, String snippet) {
		Map<String,Object> params = new HashMap<>(supplied); params.put("offset", request.offset()); params.put("size", request.size());
		String base = SUMMARY_JOINS + " WHERE " + ELIGIBLE + " AND " + predicate;
		long total = jdbc.queryForObject("SELECT count(*)" + base, params, Long.class);
		List<Map<String,Object>> rows = jdbc.queryForList("SELECT " + SUMMARY_COLUMNS + base
				+ " ORDER BY lower(u.full_name),u.id LIMIT :size OFFSET :offset", params);
		return new DirectoryRelationshipPage(rows.stream().map(this::summary).toList(), total);
	}

	private Optional<DirectoryPersonSummary> summary(UUID personId) {
		List<Map<String,Object>> rows = jdbc.queryForList("SELECT " + SUMMARY_COLUMNS + SUMMARY_JOINS
				+ " WHERE u.id=:personId AND " + ELIGIBLE, Map.of("personId", personId));
		return rows.stream().map(this::summary).findFirst();
	}

	private DirectoryRelationshipPage page(List<Map<String,Object>> rows) {
		long total = rows.isEmpty() ? 0 : ((Number) rows.getFirst().get("total")).longValue();
		return new DirectoryRelationshipPage(rows.stream().filter(row -> row.get("person_id") != null).map(row -> summary(row, (String) row.get("snippet"))).toList(), total);
	}
	private DirectoryPersonSummary summary(Map<String,Object> row) { return summary(row, null); }
	private DirectoryPersonSummary summary(Map<String,Object> row, String snippet) {
		return new DirectoryPersonSummary((UUID) row.get("person_id"), (UUID) row.get("position_id"), (String) row.get("full_name"),
				(String) row.get("preferred_name"), (String) row.get("job_role"), (String) row.get("team"), snippet, Boolean.TRUE.equals(row.get("has_photo")) ? "/api/directory/people/" + row.get("person_id") + "/photo" : null);
	}
	private static DirectoryRelationshipPage empty() { return new DirectoryRelationshipPage(List.of(), 0); }
	private static DirectoryRelationshipPage preview(DirectoryRelationshipPage page) {
		return new DirectoryRelationshipPage(page.items().subList(0, Math.min(10, page.items().size())), page.total());
	}

	private List<DirectoryFieldValue> fields(UUID personId) {
		Map<String,Object> source = jdbc.queryForMap("SELECT u.full_name,u.email,u.supplier_name,p.job_role_id,t.name AS team_name,jr.name AS role_name,"
				+ "pp.preferred_name,pp.pronouns,pp.location,pp.time_zone,pp.phone,pp.working_pattern,pp.responsibilities "
				+ "FROM app_user u JOIN org_position p ON p.id=u.position_id JOIN job_role jr ON jr.id=p.job_role_id LEFT JOIN team t ON t.id=p.team_id "
				+ "LEFT JOIN person_profile pp ON pp.person_id=u.id WHERE u.id=:personId", Map.of("personId", personId));
		Map<String, List<String>> tags = tags(personId);
		List<DirectoryFieldValue.Link> links = links(personId);
		List<Map<String,Object>> definitions = jdbc.queryForList("SELECT d.id,d.stable_key,d.label,d.origin,d.custom_field_type,h.id AS hidden_id "
				+ "FROM profile_field_definition d LEFT JOIN person_field_visibility h ON h.person_id=:personId AND h.field_definition_id=d.id "
				+ "WHERE d.active ORDER BY d.display_order,d.id", Map.of("personId", personId));
		Map<UUID,Map<String,Object>> custom = new LinkedHashMap<>();
		for (Map<String,Object> value : jdbc.queryForList("SELECT v.*,d.stable_key,d.label,o.id AS option_id,o.label AS option_label "
				+ "FROM person_custom_field_value v JOIN profile_field_definition d ON d.id=v.definition_id AND d.active "
				+ "LEFT JOIN person_field_visibility h ON h.person_id=v.person_id AND h.field_definition_id=d.id "
				+ "LEFT JOIN profile_field_option o ON o.id=v.single_option_id AND o.active WHERE v.person_id=:personId AND h.id IS NULL", Map.of("personId", personId))) {
			custom.put((UUID) value.get("definition_id"), value);
		}
		List<DirectoryFieldValue> result = new ArrayList<>();
		for (Map<String,Object> definition : definitions) {
			if (definition.get("hidden_id") != null) continue;
			UUID id = (UUID) definition.get("id"); String key = (String) definition.get("stable_key"); String label = (String) definition.get("label");
			if ("SYSTEM".equals(definition.get("origin"))) {
				DirectoryFieldValue field = systemField(id, key, label, source, tags, links);
				if (field != null) result.add(field);
			} else {
				DirectoryFieldValue field = customField(id, key, label, custom.get(id), personId);
				if (field != null) result.add(field);
			}
		}
		return List.copyOf(result);
	}

	private static DirectoryFieldValue systemField(UUID id, String key, String label, Map<String,Object> source,
			Map<String,List<String>> tags, List<DirectoryFieldValue.Link> links) {
		Object value = switch (key) {
			case "fullName" -> source.get("full_name"); case "preferredName" -> source.get("preferred_name"); case "pronouns" -> source.get("pronouns");
			case "email" -> source.get("email"); case "supplierName" -> source.get("supplier_name"); case "location" -> source.get("location");
			case "timeZone" -> source.get("time_zone"); case "phone" -> source.get("phone"); case "workingPattern" -> source.get("working_pattern");
			case "responsibilities" -> source.get("responsibilities"); case "jobRole" -> source.get("role_name"); case "team" -> source.get("team_name"); default -> null;
		};
		if ("skills".equals(key) || "expertise".equals(key)) {
			List<String> values = tags.getOrDefault(key, List.of()); return values.isEmpty() ? null : new DirectoryFieldValue.Tags(id,key,label,values);
		}
		if ("links".equals(key)) return links.isEmpty() ? null : new DirectoryFieldValue.Links(id,key,label,links);
		return value == null ? null : new DirectoryFieldValue.Text(id,key,label,(String) value);
	}

	private DirectoryFieldValue customField(UUID id, String key, String label, Map<String,Object> value, UUID personId) {
		if (value == null) return null;
		String type = (String) value.get("custom_value_type");
		return switch (type) {
			case "SHORT_TEXT" -> new DirectoryFieldValue.Text(id,key,label,(String)value.get("short_text_value"));
			case "LONG_TEXT" -> new DirectoryFieldValue.Text(id,key,label,(String)value.get("long_text_value"));
			case "DECIMAL" -> new DirectoryFieldValue.Decimal(id,key,label,((BigDecimal)value.get("decimal_value")).toPlainString());
			case "BOOLEAN" -> new DirectoryFieldValue.BooleanValue(id,key,label,(Boolean)value.get("boolean_value"));
			case "DATE" -> new DirectoryFieldValue.DateValue(id,key,label,date(value.get("date_value")));
			case "HTTPS_URL" -> new DirectoryFieldValue.Url(id,key,label,(String)value.get("https_url_value"));
			case "EMAIL" -> new DirectoryFieldValue.Email(id,key,label,(String)value.get("email_value"));
			case "PHONE" -> new DirectoryFieldValue.Phone(id,key,label,(String)value.get("phone_value"));
			case "SINGLE_SELECT" -> value.get("option_id") == null ? null : new DirectoryFieldValue.SingleSelect(id,key,label,new DirectoryFieldValue.Choice((UUID)value.get("option_id"),(String)value.get("option_label")));
			case "MULTI_SELECT" -> multiSelect(id,key,label,(UUID)value.get("id"));
			default -> null;
		};
	}
	private static LocalDate date(Object value) {
		if (value instanceof LocalDate localDate) return localDate;
		return ((Date) value).toLocalDate();
	}
	private DirectoryFieldValue multiSelect(UUID id, String key, String label, UUID valueId) {
		List<DirectoryFieldValue.Choice> choices = jdbc.queryForList("SELECT o.id,o.label FROM person_custom_field_value_option s JOIN profile_field_option o ON o.id=s.option_id AND o.active "
				+ "WHERE s.value_id=:valueId ORDER BY o.display_order,o.id", Map.of("valueId", valueId)).stream()
				.map(row -> new DirectoryFieldValue.Choice((UUID)row.get("id"),(String)row.get("label"))).toList();
		return choices.isEmpty() ? null : new DirectoryFieldValue.MultiSelect(id,key,label,choices);
	}
	private Map<String,List<String>> tags(UUID personId) {
		Map<String,List<String>> tags = new HashMap<>();
		tags.put("skills", jdbc.queryForList("SELECT value FROM person_profile_skill WHERE person_id=:personId ORDER BY display_order", Map.of("personId",personId), String.class));
		tags.put("expertise", jdbc.queryForList("SELECT value FROM person_profile_expertise WHERE person_id=:personId ORDER BY display_order", Map.of("personId",personId), String.class));
		return tags;
	}
	private List<DirectoryFieldValue.Link> links(UUID personId) {
		return jdbc.queryForList("SELECT id,link_type,label,url FROM person_profile_link WHERE person_id=:personId ORDER BY display_order", Map.of("personId",personId)).stream()
				.map(row -> new DirectoryFieldValue.Link((UUID)row.get("id"),ProfileLinkType.valueOf((String)row.get("link_type")),(String)row.get("label"),(String)row.get("url"))).toList();
	}
}

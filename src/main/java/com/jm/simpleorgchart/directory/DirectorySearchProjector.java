package com.jm.simpleorgchart.directory;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Set-based projection: no entity graph traversal or per-person repository queries. */
@Component
@org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
public class DirectorySearchProjector {
	private final NamedParameterJdbcTemplate jdbc;
	public DirectorySearchProjector(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
	public void refresh(Collection<UUID> ids) {
		if (ids.isEmpty()) return;
		var changed = jdbc.queryForList(SQL, Map.of("ids", ids), UUID.class);
		if (changed.isEmpty()) return;
		jdbc.update("DELETE FROM directory_person_search_chunk WHERE person_id IN (:ids)", Map.of("ids", changed));
		jdbc.update(CHUNKS, Map.of("ids", changed));
	}
	// Parse oversized spans with the same analyzer first, preserving compound subwords at segment boundaries.
	// Only remaining oversized analyzer tokens are segmented; complete original text stays in the header.
	// 32 KiB end-offset buckets plus a <= 1.5 KiB token bound keep each generated vector below 1 MiB.
	// Scope-local splitting means hidden values never influence directory ranking or snippet boundaries.
	private static final String CHUNKS = """
			INSERT INTO directory_person_search_chunk(person_id,scope,chunk_number,source_text)
			SELECT person_id,scope,bucket,string_agg(token,' ' ORDER BY ordinal,parsed_ordinal,segment_start)
			FROM (
				SELECT person_id,scope,token,ordinal,parsed_ordinal,segment_start,
					(sum(octet_length(token)+1) OVER (PARTITION BY person_id,scope ORDER BY ordinal,parsed_ordinal,segment_start)-1)/32768 AS bucket
				FROM directory_person_search d
				CROSS JOIN LATERAL (VALUES ('DIRECTORY',directory_text),('ADMIN',admin_text)) scoped(scope,text)
				CROSS JOIN LATERAL regexp_split_to_table(scoped.text,'[[:space:]]+') WITH ORDINALITY words(raw_token,ordinal)
				CROSS JOIN LATERAL (
					SELECT raw_token AS analyzed_token,0::bigint AS parsed_ordinal WHERE octet_length(raw_token)<=1536
					UNION ALL
					SELECT parsed.token,parsed.ordinality FROM ts_debug('simple',raw_token) WITH ORDINALITY parsed
					WHERE octet_length(raw_token)>1536 AND cardinality(parsed.lexemes)>0
				) analyzed
				CROSS JOIN LATERAL generate_series(1,length(analyzed_token),CASE WHEN octet_length(analyzed_token)>1536 THEN 256 ELSE greatest(1,length(analyzed_token)) END) segment_start
				CROSS JOIN LATERAL (SELECT substring(analyzed_token FROM segment_start FOR CASE WHEN octet_length(analyzed_token)>1536 THEN 256 ELSE length(analyzed_token) END) AS token) segment
				WHERE person_id IN (:ids) AND raw_token <> ''
			) words GROUP BY person_id,scope,bucket
			""";
	private static final String SQL = """
			WITH selected AS MATERIALIZED (SELECT id FROM app_user WHERE id IN (:ids)),
			skills AS (SELECT person_id, string_agg(value, ' ' ORDER BY display_order) AS text FROM person_profile_skill JOIN selected ON selected.id=person_id GROUP BY person_id),
			expertise AS (SELECT person_id, string_agg(value, ' ' ORDER BY display_order) AS text FROM person_profile_expertise JOIN selected ON selected.id=person_id GROUP BY person_id),
			links AS (SELECT person_id, string_agg(label || ' ' || url, ' ' ORDER BY display_order) AS text FROM person_profile_link JOIN selected ON selected.id=person_id GROUP BY person_id),
			fields AS (
				SELECT u.id AS person_id, d.id AS definition_id, d.user_hideable, f.value
				FROM selected JOIN app_user u ON u.id=selected.id
				LEFT JOIN person_profile p ON p.person_id=u.id
				LEFT JOIN org_position pos ON pos.id=u.position_id
				LEFT JOIN job_role r ON r.id=pos.job_role_id
				LEFT JOIN team t ON t.id=pos.team_id
				LEFT JOIN app_user manager ON manager.position_id=pos.manager_position_id
				LEFT JOIN skills ON skills.person_id=u.id
				LEFT JOIN expertise ON expertise.person_id=u.id
				LEFT JOIN links ON links.person_id=u.id
				CROSS JOIN LATERAL (VALUES
					('fullName', u.full_name),
					('preferredName', p.preferred_name),
					('pronouns', p.pronouns),
					('email', u.email),
					('supplierName', u.supplier_name),
					('location', p.location),
					('timeZone', p.time_zone),
					('phone', concat_ws(' ',p.phone,p.phone_digits)),
					('workingPattern', p.working_pattern),
					('responsibilities', p.responsibilities),
					('skills', skills.text),
					('expertise', expertise.text),
					('links', links.text),
					('jobRole', r.name),
					('team', t.name),
					('managerChain', manager.full_name)
				) f(key,value)
				JOIN profile_field_definition d ON d.stable_key=f.key AND d.origin='SYSTEM' AND d.active
				UNION ALL
				SELECT v.person_id, d.id, d.user_hideable,
					concat_ws(' ', v.short_text_value, v.long_text_value, v.decimal_value::text, v.boolean_value::text,
						v.date_value::text, v.https_url_value, v.email_value, v.phone_value, v.phone_digits, o.label)
				FROM selected JOIN person_custom_field_value v ON v.person_id=selected.id
				JOIN profile_field_definition d ON d.id=v.definition_id AND d.active
				LEFT JOIN profile_field_option o ON o.id=v.single_option_id AND o.active
				WHERE v.custom_value_type NOT IN ('MULTI_SELECT', 'SINGLE_SELECT') OR o.id IS NOT NULL
				UNION ALL
				SELECT v.person_id, d.id, d.user_hideable, o.label
				FROM selected JOIN person_custom_field_value v ON v.person_id=selected.id
				JOIN profile_field_definition d ON d.id=v.definition_id AND d.active
				JOIN person_custom_field_value_option choice ON choice.value_id=v.id
				JOIN profile_field_option o ON o.id=choice.option_id AND o.active
			), documents AS (
				SELECT f.person_id,
					coalesce(string_agg(f.value, ' ' ORDER BY f.definition_id, f.value) FILTER (WHERE NOT f.user_hideable OR hidden.id IS NULL), '') AS directory_text,
					coalesce(string_agg(f.value, ' ' ORDER BY f.definition_id, f.value), '') AS admin_text
				FROM fields f LEFT JOIN person_field_visibility hidden ON hidden.person_id=f.person_id AND hidden.field_definition_id=f.definition_id
				GROUP BY f.person_id
			)
			INSERT INTO directory_person_search(person_id,display_name_folded,directory_text,admin_text)
			SELECT u.id, lower(normalize(u.full_name, NFC)), normalize(d.directory_text, NFC), normalize(d.admin_text, NFC)
			FROM documents d JOIN app_user u ON u.id=d.person_id
			ON CONFLICT (person_id) DO UPDATE SET display_name_folded=excluded.display_name_folded,
				directory_text=excluded.directory_text, admin_text=excluded.admin_text
			WHERE (directory_person_search.display_name_folded,directory_person_search.directory_text,directory_person_search.admin_text)
				IS DISTINCT FROM (excluded.display_name_folded,excluded.directory_text,excluded.admin_text)
			RETURNING person_id
			""";
}

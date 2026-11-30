package com.jm.simpleorgchart.orgchart;

import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class OrgChartDisclosureRepository {
	private final JdbcTemplate jdbc;
	public OrgChartDisclosureRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
	public Map<UUID, Fields> visibleFields() {
		Map<UUID, Fields> result = new LinkedHashMap<>();
		jdbc.query("""
				SELECT u.id,
					CASE WHEN email.active AND eh.id IS NULL THEN u.email END AS email,
					CASE WHEN supplier.active AND sh.id IS NULL THEN u.supplier_name END AS supplier
				FROM app_user u
				JOIN profile_field_definition email ON email.stable_key='email'
				JOIN profile_field_definition supplier ON supplier.stable_key='supplierName'
				LEFT JOIN person_field_visibility eh ON eh.person_id=u.id AND eh.field_definition_id=email.id
				LEFT JOIN person_field_visibility sh ON sh.person_id=u.id AND sh.field_definition_id=supplier.id
				WHERE u.position_id IS NOT NULL AND u.onboarding_state IN ('COMPLETE','PROFILE_PENDING')
				""", (org.springframework.jdbc.core.RowCallbackHandler) row -> result.put(row.getObject("id", UUID.class),
					new Fields(row.getString("email"), row.getString("supplier"))));
		return result;
	}
	public record Fields(String email, String supplierName) { }
}

package com.jm.simpleorgchart.position;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class PositionOptionRepository {
	private final JdbcTemplate jdbc;
	public PositionOptionRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
	public List<PositionOptionResponse> list() {
		return jdbc.query("""
				SELECT p.id,u.full_name,jr.name AS job_role,t.name AS team
				FROM org_position p JOIN job_role jr ON jr.id=p.job_role_id
				LEFT JOIN team t ON t.id=p.team_id
				LEFT JOIN app_user u ON u.position_id=p.id AND u.onboarding_state IN ('COMPLETE','PROFILE_PENDING')
				ORDER BY p.id
				""", (row, number) -> new PositionOptionResponse(row.getObject("id", UUID.class),
					row.getString("full_name"), row.getString("job_role"), row.getString("team")));
	}
}

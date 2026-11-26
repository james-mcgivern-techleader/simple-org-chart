package com.jm.simpleorgchart.mcp;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class McpDirectoryRepositoryImpl implements McpDirectoryRepository {

	private static final int MAXIMUM_CHAIN_PEOPLE = 1_000;
	// Unicode White_Space, matching McpTeamReference's (?U)\s without depending on DB locale classes.
	private static final String TEAM_WHITESPACE =
			"[\\u0009-\\u000d\\u0020\\u0085\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000]+";

	private static final String PERSON_COLUMNS = """
			u.id, u.full_name, LOWER(u.email), u.supplier_name,
			t.id, t.name, t.colour, jr.id, jr.name,
			m.id, m.full_name, LOWER(m.email),
			(SELECT COUNT(*) FROM org_position report_position
			 JOIN app_user report ON report.position_id = report_position.id
			 WHERE report_position.manager_position_id = p.id)
			""";

	private static final String PERSON_JOINS = """
			 LEFT JOIN org_position p ON p.id = u.position_id
			 LEFT JOIN team t ON t.id = p.team_id
			 LEFT JOIN job_role jr ON jr.id = p.job_role_id
			 LEFT JOIN org_position mp ON mp.id = p.manager_position_id
			 LEFT JOIN app_user m ON m.position_id = mp.id
			""";

	private static final String PERSON_ORDER = " ORDER BY LOWER(u.full_name), LOWER(u.email), u.id";
	private static final String PERSON_AFTER = """
			 AND (LOWER(u.full_name), LOWER(u.email), u.id) > (:primary, :secondary, :afterId)
			""";
	private static final String ROLE_AFTER = """
			 WHERE (LOWER(name), name, id) > (:primary, :secondary, :afterId)
			""";

	private static final String CHAIN_CTE = """
			WITH RECURSIVE management_chain AS (
			    SELECT u.id, p.manager_position_id, ARRAY[p.id] AS path, 1 AS depth
			    FROM app_user u LEFT JOIN org_position p ON p.id = u.position_id
			    WHERE u.id = :personId
			    UNION ALL
			    SELECT manager.id, manager_position.manager_position_id,
			           chain.path || manager_position.id, chain.depth + 1
			    FROM management_chain chain
			    JOIN org_position manager_position ON manager_position.id = chain.manager_position_id
			    JOIN app_user manager ON manager.position_id = manager_position.id
			    WHERE NOT (manager_position.id = ANY(chain.path)) AND chain.depth < :fetchSize
			)
			""";

	private final EntityManager entityManager;

	public McpDirectoryRepositoryImpl(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public Optional<McpPersonView> findPersonById(UUID personId) {
		return people("u.id = :value", personId, null, 1).rows().stream().findFirst();
	}

	@Override
	public Optional<McpPersonView> findPersonByEmail(String normalizedEmail) {
		return people("LOWER(u.email) = :value", normalizedEmail, null, 1).rows().stream().findFirst();
	}

	@Override
	public Optional<McpTeamView> findTeamById(UUID teamId) {
		return team("id = :value", teamId);
	}

	@Override
	public List<McpTeamView> findTeamsByName(String name) {
		Query query = entityManager.createNativeQuery("""
				SELECT id, name, colour FROM team
				WHERE LOWER(BTRIM(REGEXP_REPLACE(name, :whitespace, ' ', 'g')))
				    = LOWER(BTRIM(REGEXP_REPLACE(:value, :whitespace, ' ', 'g')))
				LIMIT 2
				""").setParameter("value", name).setParameter("whitespace", TEAM_WHITESPACE);
		return rows(query).stream().map(row -> new McpTeamView((UUID) row[0], (String) row[1], (String) row[2])).toList();
	}

	@Override
	public McpRepositorySlice<McpPersonView> searchPeopleByName(String escapedQuery,
			McpCursor.OrderingKey after, int fetchSize) {
		return people("LOWER(u.full_name) LIKE LOWER(CONCAT('%', :value, '%')) ESCAPE '!'",
				escapedQuery, after, fetchSize);
	}

	@Override
	public McpRepositorySlice<McpPersonView> searchPeopleByEmail(String escapedQuery,
			McpCursor.OrderingKey after, int fetchSize) {
		return people("LOWER(u.email) LIKE LOWER(CONCAT('%', :value, '%')) ESCAPE '!'",
				escapedQuery, after, fetchSize);
	}

	@Override
	public McpRepositorySlice<McpPersonView> searchPeopleByTeam(String escapedQuery,
			McpCursor.OrderingKey after, int fetchSize) {
		return people("LOWER(t.name) LIKE LOWER(CONCAT('%', :value, '%')) ESCAPE '!'",
				escapedQuery, after, fetchSize);
	}

	@Override
	public McpRepositorySlice<McpPersonView> listDirectReports(UUID personId,
			McpCursor.OrderingKey after, int fetchSize) {
		return people("p.manager_position_id = (SELECT position_id FROM app_user WHERE id = :value)",
				personId, after, fetchSize);
	}

	@Override
	public McpRepositorySlice<McpPersonView> listTeamMembers(UUID teamId,
			McpCursor.OrderingKey after, int fetchSize) {
		return peopleAtPositions("team_id = :value", teamId, after, fetchSize);
	}

	@Override
	public long countTeamMembers(UUID teamId) {
		return ((Number) entityManager.createNativeQuery("""
				SELECT COUNT(*) FROM org_position p JOIN app_user u ON u.position_id = p.id
				WHERE p.team_id = :teamId
				""")
				.setParameter("teamId", teamId).getSingleResult()).longValue();
	}

	@Override
	public McpRepositorySlice<McpJobRoleView> listJobRoles(McpCursor.OrderingKey after, int fetchSize) {
		Query query = entityManager.createNativeQuery("SELECT id, name, LOWER(name) FROM job_role"
				+ (after == null ? "" : ROLE_AFTER) + " ORDER BY LOWER(name), name, id LIMIT :fetchSize");
		bindPage(query, after, fetchSize);
		List<Object[]> rows = rows(query);
		return new McpRepositorySlice<>(rows.stream()
				.map(row -> new McpJobRoleView((UUID) row[0], (String) row[1])).toList(),
				rows.stream().map(row -> new McpCursor.OrderingKey((String) row[2], (String) row[1], (UUID) row[0])).toList());
	}

	@Override
	public McpReportingChainRead reportingChain(UUID personId, int maximumRows) {
		int permittedPeople = Math.min(maximumRows, MAXIMUM_CHAIN_PEOPLE);
		Query query = entityManager.createNativeQuery(CHAIN_CTE + " SELECT " + PERSON_COLUMNS + """
				, COALESCE(chain.manager_position_id = ANY(chain.path), FALSE) AS cycle_detected,
				chain.manager_position_id IS NOT NULL AND mp.id IS NULL AS dangling_manager,
				chain.depth > :maximumRows AS limit_exceeded
				FROM management_chain chain
				JOIN app_user u ON u.id = chain.id
				""" + PERSON_JOINS + " ORDER BY chain.depth LIMIT :fetchSize");
		query.setParameter("personId", personId);
		query.setParameter("maximumRows", permittedPeople);
		query.setParameter("fetchSize", permittedPeople + 1);
		List<Object[]> rows = rows(query);
		return new McpReportingChainRead(rows.stream().map(McpDirectoryRepositoryImpl::person).toList(),
				rows.stream().anyMatch(row -> (Boolean) row[13]),
				rows.stream().anyMatch(row -> (Boolean) row[14]),
				rows.stream().anyMatch(row -> (Boolean) row[15]));
	}

	private McpRepositorySlice<McpPersonView> peopleAtPositions(String positionPredicate, Object value,
			McpCursor.OrderingKey after, int fetchSize) {
		// Materialize the selective position set before joining occupants, so the planner does not
		// scan the global person ordering and discard thousands of unrelated positions per page.
		String prefix = "WITH matching_positions AS MATERIALIZED (SELECT id FROM org_position WHERE "
				+ positionPredicate + ") ";
		return people(prefix, "app_user u JOIN matching_positions matched ON matched.id = u.position_id",
				"TRUE", value, after, fetchSize);
	}

	private McpRepositorySlice<McpPersonView> people(String predicate, Object value,
			McpCursor.OrderingKey after, int fetchSize) {
		return people("", "app_user u", predicate, value, after, fetchSize);
	}

	private McpRepositorySlice<McpPersonView> people(String prefix, String source, String predicate, Object value,
			McpCursor.OrderingKey after, int fetchSize) {
		Query query = entityManager.createNativeQuery(prefix + "SELECT " + PERSON_COLUMNS + ", LOWER(u.full_name) FROM " + source
				+ PERSON_JOINS + " WHERE " + predicate + (after == null ? "" : PERSON_AFTER)
				+ PERSON_ORDER + " LIMIT :fetchSize");
		query.setParameter("value", value);
		bindPage(query, after, fetchSize);
		List<Object[]> rows = rows(query);
		return new McpRepositorySlice<>(rows.stream().map(McpDirectoryRepositoryImpl::person).toList(),
				rows.stream().map(row -> new McpCursor.OrderingKey((String) row[13], (String) row[2], (UUID) row[0])).toList());
	}

	private Optional<McpTeamView> team(String predicate, Object value) {
		Query query = entityManager.createNativeQuery("SELECT id, name, colour FROM team WHERE " + predicate + " LIMIT 1")
				.setParameter("value", value);
		return rows(query).stream().findFirst()
				.map(row -> new McpTeamView((UUID) row[0], (String) row[1], (String) row[2]));
	}

	private static void bindPage(Query query, McpCursor.OrderingKey after, int fetchSize) {
		query.setParameter("fetchSize", fetchSize);
		if (after != null) {
			query.setParameter("primary", after.primaryFolded());
			query.setParameter("secondary", after.secondary());
			query.setParameter("afterId", after.id());
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Object[]> rows(Query query) {
		return (List<Object[]>) query.getResultList();
	}

	private static McpPersonView person(Object[] row) {
		McpTeamView team = row[4] == null ? null : new McpTeamView((UUID) row[4], (String) row[5], (String) row[6]);
		McpJobRoleView role = row[7] == null ? null : new McpJobRoleView((UUID) row[7], (String) row[8]);
		McpManagerView manager = row[9] == null ? null
				: new McpManagerView((UUID) row[9], (String) row[10], (String) row[11]);
		return new McpPersonView((UUID) row[0], (String) row[1], (String) row[2], (String) row[3],
				team, role, manager, ((Number) row[12]).longValue());
	}
}

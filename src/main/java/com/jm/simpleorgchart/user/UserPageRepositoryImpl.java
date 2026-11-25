package com.jm.simpleorgchart.user;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

public class UserPageRepositoryImpl implements UserPageRepository {

	private static final String FROM_CLAUSE = """
			 FROM app_user u
			 LEFT JOIN org_position p ON p.id = u.position_id
			 LEFT JOIN team t ON t.id = p.team_id
			 LEFT JOIN job_role jr ON jr.id = p.job_role_id
			""";

	private final EntityManager entityManager;

	public UserPageRepositoryImpl(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public UserListPage findPage(UserListQuery query) {
		String whereClause = whereClause(query);
		long totalElements = count(query, whereClause);
		List<UUID> ids = findIds(query, whereClause);
		List<User> users = hydrateInOrder(ids);
		int totalPages = totalElements == 0
				? 0
				: Math.toIntExact((totalElements + query.size() - 1) / query.size());
		return new UserListPage(users, query.page(), query.size(), totalElements, totalPages);
	}

	private long count(UserListQuery query, String whereClause) {
		Query countQuery = entityManager.createNativeQuery("SELECT COUNT(*)" + FROM_CLAUSE + whereClause);
		bindFilters(countQuery, query);
		return ((Number) countQuery.getSingleResult()).longValue();
	}

	@SuppressWarnings("unchecked")
	private List<UUID> findIds(UserListQuery query, String whereClause) {
		String sql = "SELECT u.id" + FROM_CLAUSE + whereClause + orderClause(query)
				+ " LIMIT :limit OFFSET :offset";
		Query idQuery = entityManager.createNativeQuery(sql);
		bindFilters(idQuery, query);
		idQuery.setParameter("limit", query.size());
		idQuery.setParameter("offset", (long) query.page() * query.size());
		return (List<UUID>) idQuery.getResultList();
	}

	private List<User> hydrateInOrder(List<UUID> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		List<User> hydrated = entityManager.createQuery("""
				SELECT DISTINCT u
				FROM User u
				LEFT JOIN FETCH u.roles
				WHERE u.id IN :ids
				""", User.class)
				.setParameter("ids", ids)
				.getResultList();
		Map<UUID, User> usersById = new LinkedHashMap<>();
		for (User user : hydrated) {
			usersById.put(user.getId(), user);
		}
		return presentInOrder(ids, usersById);
	}

	static <T> List<T> presentInOrder(List<UUID> ids, Map<UUID, T> valuesById) {
		return ids.stream().map(valuesById::get).filter(Objects::nonNull).toList();
	}

	private static String whereClause(UserListQuery query) {
		StringBuilder where = new StringBuilder(" WHERE 1 = 1");
		if (query.query() != null) {
			where.append(" AND LOWER(")
					.append(fieldExpression(query.searchField()))
					.append(") LIKE LOWER(CONCAT('%', :query, '%')) ESCAPE '!'");
		}
		if (query.healthFilter() == UserListQuery.HealthFilter.WITHOUT_TEAM) {
			where.append(" AND p.team_id IS NULL");
		}
		else if (query.healthFilter() == UserListQuery.HealthFilter.INCOMPLETE_PROFILE) {
			where.append(" AND u.onboarding_state <> 'COMPLETE'");
		}
		return where.toString();
	}

	private static String orderClause(UserListQuery query) {
		String expression = fieldExpression(query.sort());
		String direction = query.direction() == UserListQuery.Direction.ASC ? "ASC" : "DESC";
		StringBuilder order = new StringBuilder(" ORDER BY ");
		if (isNullable(query.sort())) {
			order.append("CASE WHEN ")
					.append(expression)
					.append(" IS NULL OR BTRIM(")
					.append(expression)
					.append(") = '' THEN 1 ELSE 0 END ASC, ");
		}
		order.append("LOWER(").append(expression).append(") ").append(direction)
				.append(", LOWER(u.full_name) ASC, u.id ASC");
		return order.toString();
	}

	private static String fieldExpression(UserListQuery.SortField field) {
		return switch (field) {
			case FULL_NAME -> "u.full_name";
			case EMAIL -> "u.email";
			case TEAM -> "t.name";
			case JOB_ROLE -> "jr.name";
			case SUPPLIER_NAME -> "u.supplier_name";
		};
	}

	private static boolean isNullable(UserListQuery.SortField field) {
		return field == UserListQuery.SortField.TEAM
				|| field == UserListQuery.SortField.JOB_ROLE
				|| field == UserListQuery.SortField.SUPPLIER_NAME;
	}

	private static void bindFilters(Query databaseQuery, UserListQuery query) {
		if (query.query() != null) {
			databaseQuery.setParameter("query", query.escapedLikeValue());
		}
	}
}

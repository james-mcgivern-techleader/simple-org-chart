package com.jm.simpleorgchart.mcp;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface McpDirectoryRepository {

	Optional<McpPersonView> findPersonById(UUID personId);

	Optional<McpPersonView> findPersonByEmail(String normalizedEmail);

	Optional<McpTeamView> findTeamById(UUID teamId);

	/** Normalize stored/input whitespace and case in PostgreSQL; return at most two matches to detect ambiguity. */
	List<McpTeamView> findTeamsByName(String name);

	/** Preserve case for PostgreSQL matching; escape ! as !!, % as !%, and _ as !_. */
	McpRepositorySlice<McpPersonView> searchPeopleByName(String escapedQuery, McpCursor.OrderingKey after, int fetchSize);

	McpRepositorySlice<McpPersonView> searchPeopleByEmail(String escapedQuery, McpCursor.OrderingKey after, int fetchSize);

	McpRepositorySlice<McpPersonView> searchPeopleByTeam(String escapedQuery, McpCursor.OrderingKey after, int fetchSize);

	McpRepositorySlice<McpPersonView> listDirectReports(UUID personId, McpCursor.OrderingKey after, int fetchSize);

	McpRepositorySlice<McpPersonView> listTeamMembers(UUID teamId, McpCursor.OrderingKey after, int fetchSize);

	long countTeamMembers(UUID teamId);

	McpRepositorySlice<McpJobRoleView> listJobRoles(McpCursor.OrderingKey after, int fetchSize);

	/** Reads at most maximumRows + 1 people, capped at 1,001, to detect an oversized chain. */
	McpReportingChainRead reportingChain(UUID personId, int maximumRows);
}

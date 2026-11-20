package com.jm.simpleorgchart.mcp;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "app.mcp", name = "enabled", havingValue = "true")
public class McpToolCatalog {

	@Bean
	McpToolResultFactory mcpToolResultFactory(JsonMapper mapper) { return new McpToolResultFactory(mapper); }

	@Bean
	McpAuditLogger mcpAuditLogger(JsonMapper mapper) { return new McpAuditLogger(mapper); }

	@Bean
	McpToolExecutor mcpToolExecutor(McpToolResultFactory results, McpAuditLogger audit) {
		return new McpToolExecutor(results, audit, Clock.systemUTC(), () -> UUID.randomUUID().toString());
	}

	@Bean
	List<SyncToolSpecification> mcpTools(McpDirectoryService directory, McpToolExecutor executor, McpToolResultFactory results) {
		return List.of(
				tool("search_people_by_name", "Find people by a case-insensitive literal full-name substring. Returns a page.",
						McpToolSchemas.searchInput(), McpToolSchemas.peoplePageOutput(), executor,
						a -> directory.searchPeopleByName(a.string("query"), a.limit(), a.string("cursor")),
						page -> page.items().size(), results::success),
				tool("search_people_by_email", "Find people by a case-insensitive literal email substring. Returns a page.",
						McpToolSchemas.searchInput(), McpToolSchemas.peoplePageOutput(), executor,
						a -> directory.searchPeopleByEmail(a.string("query"), a.limit(), a.string("cursor")),
						page -> page.items().size(), results::success),
				tool("search_people_by_team", "Find people whose team matches a case-insensitive literal name substring. Returns a page.",
						McpToolSchemas.searchInput(), McpToolSchemas.peoplePageOutput(), executor,
						a -> directory.searchPeopleByTeam(a.string("query"), a.limit(), a.string("cursor")),
						page -> page.items().size(), results::success),
				tool("get_person_by_email", "Get one person by exact normalized email address.",
						McpToolSchemas.exactPersonInput(true), McpToolSchemas.personOutput(), executor,
						a -> directory.getPersonByEmail(a.string("email")), person -> 1, results::success),
				tool("get_person_by_id", "Get one person by exact UUID.",
						McpToolSchemas.exactPersonInput(false), McpToolSchemas.personOutput(), executor,
						a -> directory.getPersonById(a.string("personId")), person -> 1, results::success),
				tool("list_direct_reports", "List immediate reports of exactly one person, identified by UUID or email. Returns a page.",
						McpToolSchemas.personReferenceInput(true), McpToolSchemas.peoplePageOutput(), executor,
						a -> directory.listDirectReports(a.string("personId"), a.string("email"), a.limit(), a.string("cursor")),
						page -> page.items().size(), results::success),
				tool("get_reporting_chain", "Get the ordered reporting chain, starting with the requested person and ending at the top-level manager. Maximum 1000 people.",
						McpToolSchemas.personReferenceInput(false), McpToolSchemas.chainOutput(), executor,
						a -> directory.getReportingChain(a.string("personId"), a.string("email")), List::size, results::chain),
				tool("list_team_members", "List members of exactly one team, identified by UUID or normalized exact name. Returns a page.",
						McpToolSchemas.teamReferenceInput(true), McpToolSchemas.peoplePageOutput(), executor,
						a -> directory.listTeamMembers(a.string("teamId"), a.string("teamName"), a.limit(), a.string("cursor")),
						page -> page.items().size(), results::success),
				tool("get_team_size", "Get the resolved team and its member count, including incomplete profiles.",
						McpToolSchemas.teamReferenceInput(false), McpToolSchemas.teamSizeOutput(), executor,
						a -> directory.getTeamSize(a.string("teamId"), a.string("teamName")), team -> 1, results::success),
				tool("list_all_job_roles", "List all job roles, including unassigned roles. Returns a page.",
						McpToolSchemas.pageInput(), McpToolSchemas.jobRolesPageOutput(), executor,
						a -> directory.listAllJobRoles(a.limit(), a.string("cursor")), page -> page.items().size(), results::success));
	}

	private static <T> SyncToolSpecification tool(String name, String description, Map<String, Object> input,
			Map<String, Object> output, McpToolExecutor executor, Function<Arguments, T> invocation,
			ToIntFunction<T> resultCount, Function<T, CallToolResult> responseFactory) {
		Tool tool = Tool.builder().name(name).description(description).inputSchema(input).outputSchema(output)
				.annotations(new ToolAnnotations(null, true, false, true, false, null)).build();
		return SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) ->
				executor.execute(name, () -> invocation.apply(new Arguments(request.arguments(), input)), resultCount, responseFactory)).build();
	}

	/** Reject undeclared fields and JSON type coercion before calling the typed facade. */
	private record Arguments(Map<String, Object> values) {
		Arguments(Map<String, Object> supplied, Map<String, Object> schema) {
			this(supplied == null ? Map.of() : supplied);
			Map<?, ?> allowed = (Map<?, ?>) schema.get("properties");
			for (var entry : values.entrySet()) {
				if (!allowed.containsKey(entry.getKey()) || entry.getValue() == null) throw invalidArgument();
			}
		}

		String string(String name) {
			Object value = values.get(name);
			if (value == null) return null;
			if (value instanceof String string) return string;
			throw invalidArgument();
		}

		Integer limit() {
			Object value = values.get("limit");
			if (value == null) return null;
			if (!(value instanceof Number number)) throw invalidArgument();
			try { return new BigDecimal(number.toString()).intValueExact(); }
			catch (NumberFormatException | ArithmeticException exception) { throw invalidArgument(); }
		}

		private static McpToolException invalidArgument() { return new McpToolException(McpErrorCode.INVALID_ARGUMENT); }
	}
}

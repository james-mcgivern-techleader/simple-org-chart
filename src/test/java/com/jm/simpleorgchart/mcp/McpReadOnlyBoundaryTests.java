package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import org.junit.jupiter.api.Test;

class McpReadOnlyBoundaryTests extends McpHttpTestSupport {

	@Test
	void entireOrganisationAndRevisionStayByteForByteUnchangedAcrossTheProtocolBoundary() {
		jdbc.sql("""
				INSERT INTO user_import_confirmation_receipt
				(actor_id, idempotency_key, request_fingerprint, preview_id, created_users, updated_users,
				 created_job_roles, created_teams, organisation_revision, created_at)
				VALUES ('10000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000001',
				 decode(repeat('ab', 32), 'hex'), '50000000-0000-0000-0000-000000000002', 3, 0, 3, 1, 7, '2026-01-01T00:00:00Z')
				""").update();
		jdbc.sql("""
				INSERT INTO organisation_import_confirmation_receipt
				(actor_id, idempotency_key, request_fingerprint, preview_id, created_people, updated_people, created_positions, updated_positions, vacant_positions,
				 created_job_roles, created_teams, recoloured_teams, organisation_revision, created_at)
				VALUES ('10000000-0000-0000-0000-000000000001', '60000000-0000-0000-0000-000000000001',
				 decode(repeat('cd', 32), 'hex'), '60000000-0000-0000-0000-000000000002', 3, 0, 3, 0, 0, 3, 1, 0, 7, '2026-01-01T00:00:00Z')
				""").update();
		// Completed-setup provenance is immutable; the configured fixture already supplies its owner.
		jdbc.sql("UPDATE application_setup SET organisation_revision = 7 WHERE id = 1").update();
		byte[] before = snapshot();
		long revision = revision();
		try (var client = initializedClient()) {
			assertCapabilities(client);
			var tools = client.listTools().tools();
			assertThat(tools).extracting(tool -> tool.name()).containsExactlyInAnyOrderElementsOf(TOOLS);
			assertThat(tools).allSatisfy(tool -> {
				assertThat(tool.name()).doesNotContain("create", "update", "delete", "import", "setup", "admin", "query", "sql");
				assertThat(tool.annotations().readOnlyHint()).isTrue();
				assertThat(tool.annotations().destructiveHint()).isFalse();
			});
			assertAllTools(client);
			for (String name : List.of("create_person", "import_organisation", "query", "get_person_by_id;DELETE FROM app_user", "../admin")) {
				assertThatThrownBy(() -> client.callTool(new CallToolRequest(name, Map.of("sql", "DELETE FROM app_user"))))
						.isInstanceOf(McpError.class);
			}
			for (String tool : TOOLS) {
				var arguments = new LinkedHashMap<>(arguments(tool));
				arguments.put("sql", "DELETE FROM app_user");
				arguments.put("clientId", "forged-client");
				arguments.put("roles", List.of("ADMIN"));
				error(client, tool, arguments, "INVALID_ARGUMENT");
			}
		}
		assertThat(revision()).isEqualTo(revision);
		assertThat(snapshot()).isEqualTo(before);
	}

	private byte[] snapshot() {
		Map<String, String> tables = new LinkedHashMap<>();
		var names = jdbc.sql("SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history' ORDER BY tablename")
				.query(String.class).list();
		assertThat(names).contains("org_position", "app_user", "app_user_role", "user_identity", "team", "job_role", "application_setup",
				"user_import_confirmation_receipt", "organisation_import_confirmation_receipt");
		for (String name : names) {
			String table = "\"" + name.replace("\"", "\"\"") + "\"";
			tables.put(name, jdbc.sql("SELECT COALESCE(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text), '[]'::jsonb)::text FROM " + table + " t")
					.query(String.class).single());
		}
		return MAPPER.writeValueAsString(tables).getBytes(StandardCharsets.UTF_8);
	}
}

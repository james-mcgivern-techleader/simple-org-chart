package com.jm.simpleorgchart.mcp;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record McpPersonView(UUID id, String fullName, String email, String supplierName,
		McpTeamView team, McpJobRoleView jobRole, McpManagerView manager, long directReportCount) {
}

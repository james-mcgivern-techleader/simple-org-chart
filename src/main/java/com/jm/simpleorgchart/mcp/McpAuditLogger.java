package com.jm.simpleorgchart.mcp;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/** Metadata-only audit boundary: never accepts arguments, results, or a throwable. */
public final class McpAuditLogger {

	private static final Logger LOGGER = LoggerFactory.getLogger(McpAuditLogger.class);
	private final JsonMapper mapper;

	public McpAuditLogger(JsonMapper mapper) { this.mapper = mapper; }

	void record(Instant timestamp, String correlationId, String clientId, String tool, String outcome,
			long durationMs, Integer resultCount) {
		Map<String, Object> event = new LinkedHashMap<>();
		event.put("timestamp", timestamp.toString());
		event.put("correlationId", correlationId);
		event.put("clientId", clientId);
		event.put("tool", tool);
		event.put("outcome", outcome);
		event.put("durationMs", durationMs);
		if (resultCount != null) event.put("resultCount", resultCount);
		LOGGER.info("{}", mapper.writeValueAsString(event));
	}
}

package com.jm.simpleorgchart.mcp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class McpToolExecutor {

	private final McpToolResultFactory results;
	private final McpAuditLogger audit;
	private final Clock clock;
	private final Supplier<String> correlationIds;

	public McpToolExecutor(McpToolResultFactory results, McpAuditLogger audit, Clock clock, Supplier<String> correlationIds) {
		this.results = results;
		this.audit = audit;
		this.clock = clock;
		this.correlationIds = correlationIds;
	}

	public <T> CallToolResult execute(String toolName, Supplier<T> invocation, ToIntFunction<T> resultCount,
			Function<T, CallToolResult> responseFactory) {
		Instant started = clock.instant();
		String correlationId = correlationIds.get();
		String clientId = null;
		String outcome = McpToolResultFactory.INTERNAL_ERROR;
		Integer count = null;
		try {
			clientId = authenticatedClientId();
			T value = invocation.get();
			CallToolResult response = responseFactory.apply(value);
			count = resultCount == null ? null : resultCount.applyAsInt(value);
			outcome = "SUCCESS";
			return response;
		}
		catch (McpToolException exception) {
			outcome = exception.code().name();
			return results.failure(exception.code(), correlationId);
		}
		catch (RuntimeException exception) {
			// The correlation ID is the diagnostic handle. No exception data crosses this boundary.
			return results.unexpectedFailure(correlationId);
		}
		finally {
			audit.record(started, correlationId, clientId, toolName, outcome,
					Math.max(0, Duration.between(started, clock.instant()).toMillis()), count);
		}
	}

	private static String authenticatedClientId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !authentication.isAuthenticated()
				|| !(authentication.getPrincipal() instanceof McpClientPrincipal principal)) {
			throw new IllegalStateException();
		}
		return principal.clientId();
	}
}

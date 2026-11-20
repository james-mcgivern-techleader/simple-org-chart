package com.jm.simpleorgchart.mcp;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import org.slf4j.Marker;

/** Drops the pinned WebMVC transport's raw-envelope diagnostic before any appender receives it. */
final class McpTransportLogPrivacyFilter extends TurboFilter implements AutoCloseable {

	private static final String TRANSPORT_LOGGER =
			"org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider";
	private final LoggerContext loggerContext;

	McpTransportLogPrivacyFilter(LoggerContext loggerContext) {
		this.loggerContext = loggerContext;
		setContext(loggerContext);
		start();
		loggerContext.addTurboFilter(this);
	}

	@Override
	public FilterReply decide(Marker marker, Logger logger, Level level, String format,
			Object[] parameters, Throwable throwable) {
		// Spring AI 2.0.2 handlePost concatenates Exception.getMessage(), which can include the
		// entire request. Deny the event (including any throwable), not merely its formatted text.
		// The transport still returns its safe HTTP 400 / "Invalid message format" response.
		return TRANSPORT_LOGGER.equals(logger.getName()) && format != null
				&& format.startsWith("Failed to deserialize message:") ? FilterReply.DENY : FilterReply.NEUTRAL;
	}

	@Override
	public void close() {
		loggerContext.getTurboFilterList().remove(this);
		stop();
	}
}

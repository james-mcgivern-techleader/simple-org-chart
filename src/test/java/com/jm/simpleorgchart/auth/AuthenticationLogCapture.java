package com.jm.simpleorgchart.auth;

import java.util.List;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

final class AuthenticationLogCapture implements AutoCloseable {

	private final Logger logger = (Logger) LoggerFactory.getLogger("com.jm.simpleorgchart.auth");
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	AuthenticationLogCapture() {
		appender.start();
		logger.addAppender(appender);
	}

	List<ILoggingEvent> events() {
		return appender.list;
	}

	@Override
	public void close() {
		logger.detachAppender(appender);
		appender.stop();
	}
}

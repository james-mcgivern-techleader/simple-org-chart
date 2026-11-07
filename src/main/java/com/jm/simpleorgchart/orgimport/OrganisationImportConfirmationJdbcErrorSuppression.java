package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;

import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.Marker;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;

final class OrganisationImportConfirmationJdbcErrorSuppression {

	private static final String HIBERNATE_JDBC_ERROR_LOGGER = "org.hibernate.orm.jdbc.error";
	private static final String SCOPE_KEY = OrganisationImportConfirmationJdbcErrorSuppression.class.getName();
	private static final String ACTIVE = "true";

	private OrganisationImportConfirmationJdbcErrorSuppression() {
	}

	static <T> T withinConfirmationPersistence(Supplier<T> operation) {
		Objects.requireNonNull(operation, "Confirmation persistence operation is required");
		String previous = MDC.get(SCOPE_KEY);
		MDC.put(SCOPE_KEY, ACTIVE);
		try {
			return operation.get();
		}
		finally {
			if (previous == null) {
				MDC.remove(SCOPE_KEY);
			}
			else {
				MDC.put(SCOPE_KEY, previous);
			}
		}
	}

	static final class Registration implements AutoCloseable {

		private final LoggerContext context;
		private final ConfirmationJdbcErrorFilter filter;
		private boolean closed;

		Registration() {
			ILoggerFactory loggerFactory = LoggerFactory.getILoggerFactory();
			if (!(loggerFactory instanceof LoggerContext loggerContext)) {
				throw new IllegalStateException("Logback is required for confirmation JDBC diagnostic suppression");
			}
			context = loggerContext;
			filter = new ConfirmationJdbcErrorFilter();
			filter.setContext(context);
			filter.start();
			withConfigurationLock(() -> context.addTurboFilter(filter));
		}

		@Override
		public synchronized void close() {
			if (closed) {
				return;
			}
			withConfigurationLock(() -> context.getTurboFilterList().remove(filter));
			filter.stop();
			closed = true;
		}

		private void withConfigurationLock(Runnable operation) {
			Lock lock = context.getConfigurationLock();
			lock.lock();
			try {
				operation.run();
			}
			finally {
				lock.unlock();
			}
		}
	}

	private static final class ConfirmationJdbcErrorFilter extends TurboFilter {

		@Override
		public FilterReply decide(
				Marker marker,
				Logger logger,
				Level level,
				String format,
				Object[] parameters,
				Throwable throwable) {
			if (isStarted()
					&& HIBERNATE_JDBC_ERROR_LOGGER.equals(logger.getName())
					&& ACTIVE.equals(MDC.get(SCOPE_KEY))) {
				return FilterReply.DENY;
			}
			return FilterReply.NEUTRAL;
		}
	}
}

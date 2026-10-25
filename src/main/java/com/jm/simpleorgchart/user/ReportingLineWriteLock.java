package com.jm.simpleorgchart.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class ReportingLineWriteLock {

	static final long REPORTING_LINE_LOCK_KEY = 0x534F435F5250544CL;

	private final JdbcTemplate jdbcTemplate;

	ReportingLineWriteLock(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	void acquire() {
		jdbcTemplate.query(
				"SELECT pg_advisory_xact_lock(?)",
				preparedStatement -> preparedStatement.setLong(1, REPORTING_LINE_LOCK_KEY),
				resultSet -> null);
	}
}

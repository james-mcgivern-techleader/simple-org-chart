package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

class DatabaseConstraintTests {

	@Test
	void extractsHibernateConstraintName() {
		var hibernateFailure = new ConstraintViolationException(
				"Write failed",
				new SQLException("Database detail"),
				"insert into team",
				"ux_team_name_lower");

		assertThat(DatabaseConstraint.name(new DataIntegrityViolationException("Write failed", hibernateFailure)))
				.contains("ux_team_name_lower");
	}

	@Test
	void extractsPostgresServerConstraintName() {
		assertThat(DatabaseConstraint.name(
				PostgresConstraintTestException.violation("ux_app_user_email_lower")))
				.contains("ux_app_user_email_lower");
	}

	@Test
	void ignoresConstraintTextInExceptionMessages() {
		var failure = new DataIntegrityViolationException(
				"constraint ux_team_name_lower",
				new SQLException("constraint ux_team_name_lower"));

		assertThat(DatabaseConstraint.name(failure)).isEmpty();
	}

	@Test
	void exposesStructuredHistoryConflictNamesForStableApiTranslation() {
		assertThat(DatabaseConstraint.name(PostgresConstraintTestException.violation("ux_history_revision")))
				.contains("ux_history_revision");
		assertThat(DatabaseConstraint.name(PostgresConstraintTestException.violation("ux_history_range_actor_key")))
				.contains("ux_history_range_actor_key");
	}

	@Test
	void returnsEmptyForPostgresErrorWithoutConstraint() {
		String fields = "SERROR\0C23505\0Mduplicate key\0\0";
		var failure = new DataIntegrityViolationException(
				"Write failed",
				new PSQLException(new ServerErrorMessage(fields)));

		assertThat(DatabaseConstraint.name(failure)).isEmpty();
	}

	@Test
	void returnsEmptyWhenNoStructuredConstraintExists() {
		assertThat(DatabaseConstraint.name(new IllegalStateException("Write failed"))).isEmpty();
	}
}

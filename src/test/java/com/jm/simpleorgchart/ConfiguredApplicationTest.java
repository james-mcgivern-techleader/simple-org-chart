package com.jm.simpleorgchart;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlMergeMode;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SqlMergeMode(SqlMergeMode.MergeMode.MERGE)
@Sql(statements = "UPDATE application_setup SET owner_user_id = NULL, step = 'COMPLETE', "
		+ "job_role_id = NULL, team_id = NULL WHERE id = 1",
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public @interface ConfiguredApplicationTest {
}

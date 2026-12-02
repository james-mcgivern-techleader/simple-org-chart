package com.jm.simpleorgchart;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlMergeMode;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@SqlMergeMode(SqlMergeMode.MergeMode.MERGE)
@Sql(scripts = "/history/configured-baseline.sql",
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public @interface ConfiguredApplicationTest {
}

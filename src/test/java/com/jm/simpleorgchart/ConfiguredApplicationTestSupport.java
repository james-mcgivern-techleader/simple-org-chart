package com.jm.simpleorgchart;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** The same minimal baseline for fixtures that start/restart application contexts manually. */
public final class ConfiguredApplicationTestSupport {
	private ConfiguredApplicationTestSupport() { }

	public static void resetBaseline(JdbcTemplate jdbc) {
		new ResourceDatabasePopulator(new ClassPathResource("history/configured-baseline.sql")).execute(jdbc.getDataSource());
	}
}

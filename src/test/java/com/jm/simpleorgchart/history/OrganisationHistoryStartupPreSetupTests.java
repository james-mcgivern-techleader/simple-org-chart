package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.junit.jupiter.api.extension.ExtendWith;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.SimpleOrgChartApplication;

@SpringBootTest
@TestPropertySource(properties = "organisation.history.verify-on-startup=true")
@Sql(scripts = "/history/reset-unclaimed.sql")
@ExtendWith(OutputCaptureExtension.class)
class OrganisationHistoryStartupPreSetupTests extends PostgresIntegrationTest {
    @Autowired ConfigurableApplicationContext application;
    @Autowired JdbcTemplate jdbc;

    @Test
    void preSetupStartupReportsReplayBlockedWithoutMutatingDatabase(CapturedOutput output) {
        var before = databaseState();
        int start = output.getAll().length();

        application.publishEvent(new ApplicationReadyEvent(new SpringApplication(SimpleOrgChartApplication.class),
                new String[0], application, Duration.ZERO));

        assertThat(output.getAll().substring(start))
                .contains("operation=startup_verify outcome=DIVERGENCE", "issue=REPLAY_BLOCKED")
                .doesNotContain("operation=startup_verify outcome=BLOCKED");
        assertThat(databaseState()).isEqualTo(before);
    }

    private Map<String, String> databaseState() {
        return List.of("application_setup", "organisation_change_set", "organisation_change_event",
                "organisation_history_cursor", "organisation_history_checkpoint",
                "organisation_history_checkpoint_fragment", "organisation_history_blob",
                "organisation_history_range_receipt", "organisation_history_range_receipt_item")
                .stream().collect(java.util.stream.Collectors.toMap(table -> table,
                        table -> jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]') FROM " + table + " t",
                                String.class)));
    }
}

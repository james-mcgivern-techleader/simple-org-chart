package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import com.jm.simpleorgchart.SimpleOrgChartApplication;

@TestPropertySource(properties="organisation.history.verify-on-startup=true")
@ExtendWith(OutputCaptureExtension.class)
class OrganisationHistoryStartupTests extends HistoryReplayTestSupport {
    @Autowired ConfigurableApplicationContext application;
    @MockitoSpyBean OrganisationHistoryIntegrityService observedIntegrity;

    @Test void readyReportsHealthyWithoutMutatingHistory(CapturedOutput output) {
        var state=current();var rows=store.pageBeforeRevision(null,200);var cursor=store.loadCursor();int start=output.getAll().length();
        ready();
        assertThat(output.getAll().substring(start)).contains("operation=startup_verify outcome=OK revision=0 eventCount=0");
        assertThat(current()).isEqualTo(state);assertThat(store.pageBeforeRevision(null,200)).isEqualTo(rows);assertThat(store.loadCursor()).isEqualTo(cursor);
    }
    @Test void readyReportsIssueCodesWithoutRepairOrPersonalData(CapturedOutput output) {
        teams.create(context,"Original","#123456");jdbc.update("UPDATE team SET name='Private startup sentinel'");
        var state=current();int start=output.getAll().length();ready();
        assertThat(output.getAll().substring(start)).contains("operation=startup_verify outcome=DIVERGENCE", "issue=LIVE_STATE_DIVERGENCE").doesNotContain("Private startup sentinel");
        assertThat(current()).isEqualTo(state);
    }
    @Test void unexpectedFailureIsReportOnlyAndDoesNotLeakException(CapturedOutput output) {
        doThrow(new IllegalStateException("Private startup failure sentinel")).when(observedIntegrity).verifyCurrent();
        int start=output.getAll().length();
        assertThatCode(this::ready).doesNotThrowAnyException();
        assertThat(output.getAll().substring(start)).contains("operation=startup_verify outcome=BLOCKED").doesNotContain("Private startup failure sentinel");
    }
    private void ready() {
        application.publishEvent(new ApplicationReadyEvent(new SpringApplication(SimpleOrgChartApplication.class),new String[0],application,Duration.ZERO));
    }
}

package com.jm.simpleorgchart.history;

import static org.mockito.Mockito.*;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import com.jm.simpleorgchart.SimpleOrgChartApplication;

class OrganisationHistoryStartupDisabledTests extends HistoryReplayTestSupport {
    @Autowired ConfigurableApplicationContext application;
    @MockitoSpyBean OrganisationHistoryIntegrityService observedIntegrity;
    @Test void normalStartupDoesNotRunHistoryVerificationByDefault() {
        clearInvocations(observedIntegrity);
        application.publishEvent(new ApplicationReadyEvent(new SpringApplication(SimpleOrgChartApplication.class),new String[0],application,Duration.ZERO));
        verifyNoInteractions(observedIntegrity);
    }
}

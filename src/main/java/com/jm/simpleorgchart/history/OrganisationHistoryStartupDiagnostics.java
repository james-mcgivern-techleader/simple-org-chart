package com.jm.simpleorgchart.history;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Explicit operator opt-in. Report only; the verifier owns an independent read-only snapshot. */
@Component
@ConditionalOnProperty(name="organisation.history.verify-on-startup",havingValue="true")
public final class OrganisationHistoryStartupDiagnostics {
    private final OrganisationHistoryIntegrityService integrity;
    public OrganisationHistoryStartupDiagnostics(OrganisationHistoryIntegrityService integrity) {this.integrity=integrity;}

    @EventListener(ApplicationReadyEvent.class)
    public void verifyAfterReady() {
        long started=System.nanoTime();UUID correlation=UUID.randomUUID();
        try {
            var result=integrity.verifyCurrent();
            OrganisationHistoryDiagnostics.log("startup_verify",result.healthy()?"OK":"DIVERGENCE",result.revision(),result.eventCount(),started,correlation);
            result.issues().stream().sorted().forEach(issue->OrganisationHistoryDiagnostics.logStartupIssue(issue,result.revision(),result.eventCount(),started,correlation));
        } catch(RuntimeException failure) {
            // Startup availability must not depend on an optional diagnostic or expose its exception.
            OrganisationHistoryDiagnostics.log("startup_verify","BLOCKED",-1,0,started,correlation);
        }
    }
}

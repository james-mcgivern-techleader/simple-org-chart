package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.SimpleOrgChartApplication;
import com.jm.simpleorgchart.setup.*;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.*;

class OrganisationHistoryRangeRestartTests extends PostgresIntegrationTest {
    @Test void closedApplicationReconcilesCommittedControlAndResumesFromDurableProgress() {
        UUID owner;UUID receipt;HistoryRangeCommand command;HistoryControlResult committed;List<String> persisted;
        try(var app=start()) {
            var jdbc=app.getBean(JdbcTemplate.class);
            new ResourceDatabasePopulator(new ClassPathResource("history/reset-unclaimed.sql")).execute(app.getBean(javax.sql.DataSource.class));
            owner=new TransactionTemplate(app.getBean(PlatformTransactionManager.class)).execute(status->{
                var actor=app.getBean(UserRepository.class).save(User.provision("Restart owner",EmailAddress.of("restart@example.com"),Set.of(UserRole.USER)));
                app.getBean(ApplicationSetupService.class).claimFirstLogin(actor);return actor.getId();
            });
            var workflow=app.getBean(SetupWorkflowService.class);
            workflow.createJobRole(owner,new JobRoleRequest("Engineer"));workflow.skipTeam(owner);
            workflow.completeProfile(owner,new UserProfileCommand("Restart owner",null,null,UUID.randomUUID(),null));
            var context=new OrganisationChangeContext(new OrganisationChangeActor(owner,"Restart owner"),OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);
            var teams=app.getBean(TeamService.class);var store=app.getBean(OrganisationHistoryStore.class);
            teams.create(context,"First","#123456");var first=store.pageBeforeRevision(null,1).getFirst();
            teams.create(context,"Second","#123456");var second=store.pageBeforeRevision(null,1).getFirst();
            command=new HistoryRangeCommand(owner,2,List.of(second.id(),first.id()),UUID.randomUUID());
            receipt=app.getBean(OrganisationHistoryRangeTransactions.class).claim(command,OrganisationChangeKind.UNDO);
            committed=app.getBean(OrganisationHistoryRangeItemExecutor.class).execute(receipt,0,2);
            assertThat(store.findRangeItems(owner,receipt).getFirst().status()).isEqualTo(HistoryRangeItemStatus.UNSTARTED);
            persisted=database(jdbc);
        }
        try(var restarted=start()) {
            var jdbc=restarted.getBean(JdbcTemplate.class);assertThat(database(jdbc)).isEqualTo(persisted);
            var ranges=restarted.getBean(OrganisationHistoryRangeService.class);
            assertThat(ranges.receipt(owner,receipt).completedCount()).isEqualTo(1);
            assertThat(database(jdbc)).isEqualTo(persisted);
            var result=ranges.undoRange(command);
            assertThat(result.status()).isEqualTo(HistoryRangeReceipt.Status.COMPLETED);assertThat(result.completedCount()).isEqualTo(2);
            assertThat(result.items().getFirst().controlChangeSetId()).isEqualTo(committed.changeSetId());assertThat(result.head().revision()).isEqualTo(4);
            persisted=database(jdbc);assertThat(ranges.undoRange(command)).isEqualTo(result);assertThat(database(jdbc)).isEqualTo(persisted);
            assertThat(restarted.getBean(OrganisationHistoryIntegrityService.class).verifyCurrent().healthy()).isTrue();
        }
    }
    List<String> database(JdbcTemplate jdbc) {
        return List.of("team","application_setup","organisation_change_set","organisation_change_event","organisation_history_cursor","organisation_history_range_receipt","organisation_history_range_receipt_item").stream().map(table->
                jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]') FROM "+table+" t",String.class)).toList();
    }
    ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(SimpleOrgChartApplication.class).web(WebApplicationType.SERVLET).run(
                "--spring.datasource.url="+POSTGRESQL.getJdbcUrl(),"--spring.datasource.username="+POSTGRESQL.getUsername(),"--spring.datasource.password="+POSTGRESQL.getPassword(),
                "--app.security.oidc.issuer=https://issuer.example.test","--app.security.oidc.authorization-uri=https://browser.example.test/authorize",
                "--app.security.oidc.token-uri=http://oidc:8080/token","--app.security.oidc.user-info-uri=http://oidc:8080/userinfo",
                "--app.security.oidc.jwk-set-uri=http://oidc:8080/jwks","--app.security.oidc.end-session-uri=https://browser.example.test/logout",
                "--app.security.oidc.client-id=simple-org-chart","--app.security.oidc.client-secret=test-secret","--app.security.oidc.scopes=openid,profile,email",
                "--app.security.oidc.redirect-uri={baseUrl}/login/oauth2/code/{registrationId}","--server.servlet.session.cookie.secure=false","--server.port=0");
    }
}

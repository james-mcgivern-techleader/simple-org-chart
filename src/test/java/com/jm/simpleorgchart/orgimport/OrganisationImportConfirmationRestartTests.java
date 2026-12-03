package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.SimpleOrgChartApplication;
import com.jm.simpleorgchart.jobrole.*;
import com.jm.simpleorgchart.team.*;
import com.jm.simpleorgchart.user.*;

class OrganisationImportConfirmationRestartTests extends PostgresIntegrationTest {
	@Test void closedApplicationAndFreshSessionReplayOnlyThePersistedResult() {
		UUID actor; StoredOrganisationImportPreview preview; OrganisationImportConfirmationResult initial;
		var key=new ImportIdempotencyKey(UUID.randomUUID()); List<String> persisted;
		try(var context=start()) {
			var jdbc=context.getBean(JdbcTemplate.class);
			com.jm.simpleorgchart.ConfiguredApplicationTestSupport.resetBaseline(jdbc);
			var role=context.getBean(JobRoleRepository.class).saveAndFlush(JobRole.create("Engineer"));
			var team=context.getBean(TeamRepository.class).saveAndFlush(Team.create("Current","#112233"));
			var position=context.getBean(com.jm.simpleorgchart.position.PositionRepository.class).saveAndFlush(com.jm.simpleorgchart.position.Position.create(null,team.getId(),role));
			var admin=context.getBean(UserRepository.class).saveAndFlush(User.create("Restart Admin",EmailAddress.of("admin@example.com"),position.getId(),Set.of(UserRole.USER,UserRole.ADMIN)));
			actor=admin.getId();
			var source=OrganisationImportFixtures.document(List.of(new OrganisationDocumentV1.TeamEntry("New","#aabbcc")),List.of(new OrganisationDocumentV1.JobRoleEntry("New Role")),
				List.of(new OrganisationDocumentV1.PersonEntry("Restart Person","restart@example.com",null,false)));
			var baseline=context.getBean(OrganisationDataSnapshotReader.class).read();
			preview=new StoredOrganisationImportPreview(UUID.randomUUID(),actor,source,OrganisationExistingEmailStrategy.REPLACE,baseline,Map.of(),
				new OrganisationImportEngine().evaluate(actor,source,OrganisationExistingEmailStrategy.REPLACE,Map.of(),baseline),false);
			var session=new OrganisationImportWorkflowSession();session.replace(preview);
			initial=service(context,session).confirm(actor,preview.id(),key,OrganisationConfirmationTestSupport.etag(preview));
			assertThat(initial).isEqualTo(new OrganisationImportConfirmationResult(preview.id(),1,0,1,0,1,1,0,0,1));
			persisted=database(jdbc);
		}
		try(var restarted=start()) {
			var jdbc=restarted.getBean(JdbcTemplate.class);assertThat(database(jdbc)).isEqualTo(persisted);
			var session=new OrganisationImportWorkflowSession();
			assertThat(service(restarted,session).confirm(actor,preview.id(),key,OrganisationConfirmationTestSupport.etag(preview))).isEqualTo(initial);
			assertThat(session.current(actor)).isEmpty();assertThat(database(jdbc)).isEqualTo(persisted);
		}
	}
	OrganisationImportConfirmationService service(ConfigurableApplicationContext context,OrganisationImportWorkflowSession session) {
		return new OrganisationImportConfirmationService(context.getBean(OrganisationImportConfirmationReceiptRepository.class),session,context.getBean(OrganisationImportConfirmationApplier.class));
	}
	List<String> database(JdbcTemplate jdbc) {
		return List.of("org_position","app_user","app_user_role","team","job_role","application_setup","organisation_import_confirmation_receipt",
			"organisation_change_set","organisation_change_event","organisation_history_checkpoint","organisation_history_checkpoint_fragment","organisation_history_cursor").stream().map(t ->
			jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]') FROM "+t+" t",String.class)).toList();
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

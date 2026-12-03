package com.jm.simpleorgchart.history.api;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.setup.*;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.profilefield.*;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest @AutoConfigureMockMvc @Sql(scripts="/history/reset-unclaimed.sql")
class OrganisationHistoryApiComponentTests extends PostgresIntegrationTest {
    @Test void comparisonsExposeCompleteHistoricalChartsAndSanitizeBoundedDateErrors() throws Exception {
        var baseline=store.findChangeSetAtRevision(0).orElseThrow();teams.create(context,"Historical team","#123456");
        var latest=store.pageBeforeRevision(null,1).getFirst();
        mvc.perform(get("/api/history/boundaries").with(login(owner))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.baseline.revision").value(0)).andExpect(jsonPath("$.latest.revision").value(1));
        var body=mvc.perform(get("/api/history/compare").param("from",baseline.committedAt().toString()).param("to",latest.committedAt().toString()).with(login(owner)))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.from.revision").value(0)).andExpect(jsonPath("$.to.revision").value(1))
            .andExpect(jsonPath("$.fromChart.nodes.length()").value(1)).andExpect(jsonPath("$.toChart.people[0].fullName").value("Original owner")).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("private-subject","private-token","payload","phoneDigits","version","imageBytes","displayArguments");
        for(String bad:List.of("bad","2026-01-01","2026-01-01T00:00:00"," "+baseline.committedAt(),"x".repeat(100),"+10000-01-01T00:00:00Z"))
            mvc.perform(get("/api/history/compare").param("from",bad).param("to",latest.committedAt().toString()).with(login(owner))).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/compare").with(login(owner))).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/compare").param("from",baseline.committedAt().toString(),latest.committedAt().toString()).param("to",latest.committedAt().toString()).with(login(owner))).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/compare").param("from",baseline.committedAt().minusNanos(1).toString()).param("to",latest.committedAt().toString()).with(login(owner))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("HISTORY_BEFORE_BASELINE"));
        var reader=users.saveAndFlush(User.provision("Compare reader",EmailAddress.of("compare-reader@example.com"),Set.of(UserRole.USER)));
        for(String path:List.of("/api/history/boundaries","/api/history/compare")) {
            mvc.perform(get(path).with(login(reader.getId()))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
            mvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
        }
        jdbc.update("UPDATE organisation_change_event SET schema_version=99");
        mvc.perform(get("/api/history/compare").param("from",baseline.committedAt().toString()).param("to",latest.committedAt().toString()).with(login(owner))).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_INTEGRITY_ERROR"));
    }
    @Autowired MockMvc mvc;@Autowired UserRepository users;@Autowired ApplicationSetupService setup;@Autowired SetupWorkflowService workflow;
    @Autowired PlatformTransactionManager transactions;@Autowired TeamService teams;@Autowired OrganisationHistoryStore store;@Autowired JsonMapper json;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired CustomFieldDefinitionService fields;@Autowired ProfileFieldOptionRepository options;
    UUID owner;OrganisationChangeContext context;
    @BeforeEach void baseline(){owner=new TransactionTemplate(transactions).execute(s->{var u=users.save(User.provision("Original owner",EmailAddress.of("owner@example.com"),Set.of(UserRole.USER)));setup.claimFirstLogin(u);return u.getId();});workflow.createJobRole(owner,new JobRoleRequest("Engineer"));workflow.skipTeam(owner);workflow.completeProfile(owner,new UserProfileCommand("Original owner",null,null,UUID.randomUUID(),null));context=new OrganisationChangeContext(new OrganisationChangeActor(owner,"Original owner"),OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);}
    org.springframework.test.web.servlet.request.RequestPostProcessor login(UUID id){var token=new OidcIdToken("private-token",Instant.now(),Instant.now().plusSeconds(300),Map.of("iss","https://private-issuer","sub","private-subject"));return oidcLogin().oidcUser(new LocalOidcUser(id,new DefaultOidcUser(Set.of(),token)));}
    @Test void newestFirstPagesIncludeBaselineWithoutGapsOrDuplicates() throws Exception {
        for(int i=0;i<4;i++)teams.create(context,"Team "+i,"#123456");
        var first=mvc.perform(get("/api/history").param("limit","2").with(login(owner))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.items[0].revision").value(4)).andExpect(jsonPath("$.items[1].revision").value(3)).andExpect(jsonPath("$.nextBeforeRevision").value(3)).andReturn();
        mvc.perform(get("/api/history").param("limit","2").param("beforeRevision","3").with(login(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].revision").value(2)).andExpect(jsonPath("$.items[1].revision").value(1));
        mvc.perform(get("/api/history").param("beforeRevision","1").with(login(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].revision").value(0)).andExpect(jsonPath("$.items[0].stackStatus").value("BASELINE")).andExpect(jsonPath("$.nextBeforeRevision").isEmpty());
        assertThat(first.getResponse().getContentAsString()).doesNotContain("private-token","private-issuer","private-subject","payload","sha256");
    }
    @Test void headAndDetailUseCapturedActorAndOrderedHumanValues() throws Exception {
        var team=teams.create(context,"Product","#123456");teams.replace(context,team.getId(),"Platform","#654321");var change=store.pageBeforeRevision(null,1).getFirst();
        mvc.perform(get("/api/history/head").with(login(owner))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.revision").value(2)).andExpect(jsonPath("$.activeChangeSetId").value(change.id().toString())).andExpect(jsonPath("$.undoDepth").value(2)).andExpect(jsonPath("$.redoDepth").value(0));
        mvc.perform(get("/api/history/"+change.id()).with(login(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.summary.actor.displayName").value("Original owner")).andExpect(jsonPath("$.events[0].sequence").value(0)).andExpect(jsonPath("$.events[0].changes[0].previous.values[0]").value("Product")).andExpect(jsonPath("$.events[0].changes[0].current.values[0]").value("Platform"));
    }
    @Test void validationNotFoundAndSecurityFailuresAreNonCacheable() throws Exception {
        for(String query:List.of("?limit=0","?limit=201","?beforeRevision=-1","/not-a-uuid"))mvc.perform(get("/api/history"+query).with(login(owner))).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/"+UUID.randomUUID()).with(login(owner))).andExpect(status().isNotFound()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_NOT_FOUND"));
        var user=users.saveAndFlush(User.provision("Reader",EmailAddress.of("reader@example.com"),Set.of(UserRole.USER)));
        for(String path:List.of("/api/history","/api/history/head","/api/history/"+store.pageBeforeRevision(null,1).getFirst().id(),"/api/history/"+UUID.randomUUID())){
            mvc.perform(get(path).with(login(user.getId()))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
            mvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
        }
        mvc.perform(post("/api/history/undo").with(login(owner))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
    }
    @Test void unsupportedHistoryReturnsSanitizedNonCacheableError() throws Exception {
        teams.create(context,"Private team","#123456");var change=store.pageBeforeRevision(null,1).getFirst();jdbc.update("UPDATE organisation_change_event SET schema_version=2 WHERE change_set_id=?",change.id());
        var result=mvc.perform(get("/api/history/"+change.id()).with(login(owner))).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_UNAVAILABLE")).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("Private team","schema_version","IllegalArgumentException","payload");
        var control=mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("expectedRevision",1,"targetChangeSetId",change.id())))).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_UNAVAILABLE")).andReturn();
        assertThat(control.getResponse().getContentAsString()).doesNotContain("Private team","schema_version","IllegalArgumentException","payload");
        assertThat(jdbc.queryForObject("SELECT revision FROM organisation_history_cursor",Long.class)).isEqualTo(1);
    }
    @Test void baselineIntegrityFailuresAreSanitizedAfterAdministratorAuthorization() throws Exception {
        var user=users.saveAndFlush(User.provision("Reader",EmailAddress.of("denied@example.com"),Set.of(UserRole.USER)));
        jdbc.update("UPDATE organisation_history_checkpoint SET schema_version=99 WHERE revision=0 AND reason='BASELINE'");
        mvc.perform(get("/api/history/head").with(login(user.getId()))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/head").with(login(owner))).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_UNAVAILABLE"));
    }
    @Test void capturedActorAndPreviousValuesSurviveLaterRenameAndDeletion() throws Exception {
        var team=teams.create(context,"Historical team","#123456");var original=store.pageBeforeRevision(null,1).getFirst();teams.replace(context,team.getId(),"Renamed team","#abcdef");teams.delete(context,team.getId());
        jdbc.update("UPDATE app_user SET full_name='Renamed owner' WHERE id=?",owner);
        mvc.perform(get("/api/history/"+original.id()).with(login(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.summary.actor.displayName").value("Original owner")).andExpect(jsonPath("$.events[0].subject.displayName").value("Historical team"));
        var viewer=users.saveAndFlush(User.provision("New administrator",EmailAddress.of("viewer@example.com"),Set.of(UserRole.USER,UserRole.ADMIN)));
        jdbc.update("DELETE FROM app_user WHERE id=?",owner);
        mvc.perform(get("/api/history/"+original.id()).with(login(viewer.getId()))).andExpect(status().isOk()).andExpect(jsonPath("$.summary.actor.displayName").value("Original owner"));
    }
    @Test void optionDetailSerializesHistoricalIdentityAfterLaterRenameAndDeletion() throws Exception {
        var definition=fields.create(context,optionCommand(List.of(new CustomFieldDefinitionCommand.Option(null,"English",0,true),new CustomFieldDefinitionCommand.Option(null,"French",1,true))));
        var stored=options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definition.getId());
        UUID english=stored.get(0).getId(),french=stored.get(1).getId();
        definition=fields.replace(context,definition.getId(),optionCommand(List.of(new CustomFieldDefinitionCommand.Option(english,"English",1,false),new CustomFieldDefinitionCommand.Option(french,"French",0,true))),definition.getVersion());
        var change=store.pageBeforeRevision(null,1).getFirst();
        definition=fields.replace(context,definition.getId(),optionCommand(List.of(new CustomFieldDefinitionCommand.Option(english,"Later English",1,false),new CustomFieldDefinitionCommand.Option(french,"Later French",0,true))),definition.getVersion());
        fields.delete(context,definition.getId(),definition.getVersion());
        var response=mvc.perform(get("/api/history/"+change.id()).with(login(owner))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andReturn().getResponse().getContentAsString();
        var events=json.readTree(response).get("events");assertThat(events.size()).isEqualTo(3);
        Set<String> projected=new HashSet<>();
        for(var event:events){
            var identity=event.get("changes").get(0);assertThat(identity.get("field").asString()).isEqualTo("option");
            var previous=identity.get("previous").get("references").get(0);var current=identity.get("current").get("references").get(0);
            assertThat(previous).isEqualTo(current);assertThat(current.get("type").asString()).isEqualTo("option");
            String label=current.get("displayName").asString();assertThat(current.get("id").asString()).isEqualTo(label.equals("English")?english.toString():french.toString());
            assertThat(event.get("prose").asString()).contains("Languages option “"+label+"”");projected.add(event.get("eventType").asString()+":"+label);
        }
        assertThat(projected).containsExactlyInAnyOrder("profile-field.option-activation-changed:English","profile-field.options-reordered:English","profile-field.options-reordered:French");
        assertThat(response).doesNotContain("Later English","Later French","displayArguments","payload");
    }
    private static CustomFieldDefinitionCommand optionCommand(List<CustomFieldDefinitionCommand.Option> options){return new CustomFieldDefinitionCommand("languages",CustomFieldType.SINGLE_SELECT,"Languages",null,"Profile",0,true,true,options);}
    @Test void administratorControlsRequireCsrfAndExactRevisionAndReturnConcreteNewRevision() throws Exception {
        teams.create(context,"Reversible","#123456");var target=store.pageBeforeRevision(null,1).getFirst();
        String request=json.writeValueAsString(Map.of("expectedRevision",1,"targetChangeSetId",target.id()));
        mvc.perform(post("/api/history/undo").with(login(owner)).contentType("application/json").content(request)).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(request)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.revision").value(2)).andExpect(jsonPath("$.kind").value("UNDO")).andExpect(jsonPath("$.targetChangeSetId").value(target.id().toString()));
        mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(request)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HISTORY_CONFLICT"));
        mvc.perform(post("/api/history/redo").with(login(owner)).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("expectedRevision",2,"targetChangeSetId",target.id())))).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(3)).andExpect(jsonPath("$.kind").value("REDO"));
    }
    @Test void controlValidationAuthorizationAndUnknownTargetsDoNotLeakAndAreNotCached() throws Exception {
        for(String body:List.of("{}","{\"expectedRevision\":-1,\"targetChangeSetId\":\""+UUID.randomUUID()+"\"}","not-json"))mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        String request=json.writeValueAsString(Map.of("expectedRevision",0,"targetChangeSetId",UUID.randomUUID()));
        mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(request)).andExpect(status().isNotFound()).andExpect(header().string("Cache-Control","no-store"));
        var user=users.saveAndFlush(User.provision("Reader",EmailAddress.of("control-reader@example.com"),Set.of(UserRole.USER)));
        mvc.perform(post("/api/history/undo").with(login(user.getId())).with(csrf()).contentType("application/json").content(request)).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(post("/api/history/redo").with(csrf()).contentType("application/json").content(request)).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
    }
    @Test void controlRevisionMustBeAJsonIntegerAndUnexpectedFieldsAreRejected() throws Exception {
        for(String value:List.of("\"0\"","0.0","0.5","true","9223372036854775808")){
            String body="{\"expectedRevision\":"+value+",\"targetChangeSetId\":\""+UUID.randomUUID()+"\"}";
            mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        }
        mvc.perform(post("/api/history/undo").with(login(owner)).with(csrf()).contentType("application/json").content("{\"expectedRevision\":0,\"targetChangeSetId\":\""+UUID.randomUUID()+"\",\"actor\":\"forged\"}")).andExpect(status().isBadRequest());
    }
    @Test void rangesReturnActorScopedDurableReceiptsAndLostResponseRetriesDoNotRepeatControls() throws Exception {
        teams.create(context,"First range item","#123456");var first=store.pageBeforeRevision(null,1).getFirst();teams.create(context,"Second range item","#abcdef");var second=store.pageBeforeRevision(null,1).getFirst();
        var key=UUID.randomUUID();String body=json.writeValueAsString(Map.of("expectedRevision",2,"targetChangeSetIds",List.of(second.id(),first.id())));
        var result=mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.status").value("COMPLETED")).andExpect(jsonPath("$.completedCount").value(2)).andExpect(jsonPath("$.head.revision").value(4)).andReturn().getResponse().getContentAsString();
        String receipt=json.readTree(result).get("receiptId").asString();
        mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(content().json(result));
        mvc.perform(get("/api/history/ranges/"+receipt).with(login(owner))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(content().json(result));
        var other=users.saveAndFlush(User.provision("Other administrator",EmailAddress.of("other-range@example.com"),Set.of(UserRole.USER,UserRole.ADMIN)));
        mvc.perform(get("/api/history/ranges/"+receipt).with(login(other.getId()))).andExpect(status().isNotFound()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(post("/api/history/redo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup",Long.class)).isEqualTo(4);
        assertThat(result).doesNotContain("requestFingerprint","private-token","private-subject","payload","First range item");
    }
    @Test void rangeValidationAndSecurityUseNoStoreAndStrictIdempotencyHeaders() throws Exception {
        teams.create(context,"First","#123456");var target=store.pageBeforeRevision(null,1).getFirst();String body=json.writeValueAsString(Map.of("expectedRevision",1,"targetChangeSetIds",List.of(target.id())));
        mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        for(String key:List.of("not-uuid"," "+UUID.randomUUID(),UUID.randomUUID()+","+UUID.randomUUID()))mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",UUID.randomUUID(),UUID.randomUUID()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        for(String invalid:List.of("{}","{\"expectedRevision\":\"1\",\"targetChangeSetIds\":[\""+target.id()+"\"]}","{\"expectedRevision\":1,\"targetChangeSetIds\":[]}","{\"expectedRevision\":1,\"targetChangeSetIds\":[\""+target.id()+"\"],\"actor\":\"forged\"}"))
            mvc.perform(post("/api/history/undo-range").with(login(owner)).with(csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(invalid)).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(post("/api/history/undo-range").with(login(owner)).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body)).andExpect(status().isForbidden());
        var reader=users.saveAndFlush(User.provision("Range reader",EmailAddress.of("range-reader@example.com"),Set.of(UserRole.USER)));
        mvc.perform(post("/api/history/undo-range").with(login(reader.getId())).with(csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body)).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/history/ranges/"+UUID.randomUUID())).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_range_receipt",Long.class)).isZero();
    }
}

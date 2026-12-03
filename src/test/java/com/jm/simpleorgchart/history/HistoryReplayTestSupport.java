package com.jm.simpleorgchart.history;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.SetupWorkflowService;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.user.*;

@SpringBootTest
@Sql(scripts = "/history/reset-unclaimed.sql")
abstract class HistoryReplayTestSupport extends PostgresIntegrationTest {
    @Autowired OrganisationHistoryStore store;
    @Autowired OrganisationHistoryStateReader reader;
    @Autowired OrganisationHistoryStateCodec stateCodec;
    @Autowired OrganisationHistoryReplayService replay;
    @Autowired OrganisationHistoryCheckpointService checkpoints;
    @Autowired OrganisationHistoryIntegrityService integrity;
    @Autowired ApplicationSetupService setup;
    @Autowired SetupWorkflowService workflow;
    @Autowired UserRepository users;
    @Autowired TeamService teams;
    @Autowired JobRoleService roles;
    @Autowired PersonProfileService profiles;
    @Autowired ProfilePhotoService photos;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    final OrganisationHistoryEventCodec codec = new OrganisationHistoryEventCodec();
    UUID owner;
    OrganisationChangeContext context;

    @BeforeEach void establishRealBaseline() {
        owner = new TransactionTemplate(transactions).execute(status -> {
            var person = users.save(User.provision("Replay owner", EmailAddress.of("replay@example.com"), Set.of(UserRole.USER)));
            setup.claimFirstLogin(person); return person.getId();
        });
        workflow.createJobRole(owner, new JobRoleRequest("Engineer"));
        workflow.skipTeam(owner);
        workflow.completeProfile(owner, new UserProfileCommand("Replay owner", null, null, UUID.randomUUID(), null));
        context = new OrganisationChangeContext(new OrganisationChangeActor(owner,"Replay owner"),OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);
    }
    long revision() { return jdbc.queryForObject("SELECT organisation_revision FROM application_setup WHERE id=1",Long.class); }
    StoredOrganisationChangeSet latest() { return store.pageBeforeRevision(null,1).getFirst(); }
    OrganisationHistoryState current() { return reader.readCurrent(); }
    void location(String value) { profiles.replaceStandard(context,owner,new StandardProfileCommand(null,null,value,null,null,null,null,List.of(),List.of(),List.of()),Set.of(),profiles.read(owner).version()); }
    void control(StoredOrganisationChangeSet target, boolean redo) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var cursor = store.loadCursor().orElseThrow();
            var original = store.findEvents(target.id()).stream().map(codec::decode).toList();
            var events = redo ? original : original.reversed().stream().map(OrganisationHistoryEvent::inverse).toList();
            var change = store.appendChangeSet(new OrganisationChangeSetDraft(cursor.revision()+1,Instant.now(),owner,"Replay owner",
                    redo?OrganisationChangeKind.REDO:OrganisationChangeKind.UNDO,redo?OrganisationChangeSource.REDO:OrganisationChangeSource.UNDO,
                    null,null,null,target.parentChangeSetId(),redo?null:target.id(),redo?target.id():null,Map.of()),events.stream().map(codec::encode).toList());
            store.updateCursor(cursor.revision(),new StoredHistoryCursor(change.revision(),redo?target.id():target.parentChangeSetId(),redo?null:target.id()));
            jdbc.update("UPDATE application_setup SET organisation_revision=? WHERE id=1",change.revision());
        });
    }
}

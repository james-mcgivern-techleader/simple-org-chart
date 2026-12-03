package com.jm.simpleorgchart.directory;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.team.*;
import com.jm.simpleorgchart.jobrole.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role",
    "DELETE FROM profile_field_option", "DELETE FROM profile_field_definition WHERE origin='CUSTOM'"})
class DirectorySearchProjectionComponentTests extends PostgresIntegrationTest {
    @Autowired UserService users;
    @Autowired UserProfileService identityProfiles;
    @Autowired com.jm.simpleorgchart.auth.AuthenticatedUserService provisioning;
    @Autowired PositionService positions;
    @Autowired TeamService teams;
    @Autowired JobRoleService roles;
    @Autowired PersonProfileService profiles;
    @Autowired CustomProfileValueService values;
    @Autowired CustomFieldDefinitionService definitions;
    @Autowired ProfileFieldOptionRepository options;
    @Autowired DirectorySearchDocumentRepository search;
    @Autowired JdbcTemplate jdbc;
    @Autowired DirectorySearchRefreshService refresh;
    @Autowired PlatformTransactionManager transactions;

    @Test void indexesIdentityStructureAndAllStandardSearchShapesWithoutTransitivePeople() {
        UUID role = roles.create(administrator(), "Engineer").getId(); UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
        User manager = person("Bossword", "boss@example.test", null, role, team);
        User person = person("Élodie O'Reilly", "elodie@example.test", manager.getPositionId(), role, team);
        User peer = person("Peerword", "peer@example.test", manager.getPositionId(), role, team);
        User report = person("Reportword", "report@example.test", person.getPositionId(), role, team);
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), new StandardProfileCommand(null,null,null,null,"+44 20 7946 0018",null,"Kubernetes proseword",List.of("skillword"),List.of("expertword"), List.of(new StandardProfileCommand.Link(null,ProfileLinkType.OTHER,"Portfolio","https://example.test/portfolio"))), Set.of(), 0);
        for (String term : List.of("ÉLODIE", "O'Reilly", "elodie@example.test", "44207946", "https://example.test/portfolio", "proseword", "skillword", "expertword", "Engineer", "Platform", "Bossword")) {
            assertThat(ids(term, DirectorySearchDocument.Scope.DIRECTORY)).as(term).contains(person.getId());
        }
        var current = profiles.getOrCreate(person.getId());
        var hiddenCommand = new StandardProfileCommand(null,null,null,null,"+44 20 7946 0018",null,"Kubernetes proseword",List.of("skillword"),List.of("expertword"),
            List.of(new StandardProfileCommand.Link(current.links().getFirst().id(),ProfileLinkType.OTHER,"Portfolio","https://example.test/portfolio")));
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),hiddenCommand,Set.of(SystemProfileField.PHONE.id(),SystemProfileField.EMAIL.id(),SystemProfileField.SKILLS.id(),SystemProfileField.EXPERTISE.id(),SystemProfileField.LINKS.id()),current.version());
        for (String term : List.of("44207946","elodie@example.test","skillword","expertword","https://example.test/portfolio")) {
            assertThat(ids(term,DirectorySearchDocument.Scope.DIRECTORY)).doesNotContain(person.getId());
            assertThat(ids(term,DirectorySearchDocument.Scope.ADMIN)).contains(person.getId());
        }
        assertThat(ids("Peerword", DirectorySearchDocument.Scope.DIRECTORY)).doesNotContain(person.getId());
        assertThat(ids("Reportword", DirectorySearchDocument.Scope.DIRECTORY)).doesNotContain(person.getId());
    }
    @Test void hideIsAtomicAcrossTwoSessionsAndCannotAffectDirectoryRankCountOrSnippet() throws Exception {
        User person = simplePerson("Jamie");
        var profile = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard("secretword secretword", null), Set.of(), 0);
        var before = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Jamie", 0, 25));
        CountDownLatch written = new CountDownLatch(1), commit = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<?> writer = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard("secretword secretword", null), Set.of(SystemProfileField.RESPONSIBILITIES.id()), profile.version());
                written.countDown();
                try { if (!commit.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out"); }
                catch (InterruptedException ex) { throw new RuntimeException(ex); }
            }));
            try {
                assertThat(written.await(20, TimeUnit.SECONDS)).isTrue();
                assertThat(ids("secretword", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
                assertThat(ids("secretword", DirectorySearchDocument.Scope.ADMIN)).contains(person.getId());
            } finally { commit.countDown(); }
            writer.get(20, TimeUnit.SECONDS);
        }
        assertThat(ids("secretword", DirectorySearchDocument.Scope.DIRECTORY)).isEmpty();
        assertThat(ids("secretword", DirectorySearchDocument.Scope.ADMIN)).contains(person.getId());
        var after = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Jamie", 0, 25));
        assertThat(after.total()).isEqualTo(before.total());
        assertThat(after.items().getFirst().rank()).isEqualTo(before.items().getFirst().rank());
        assertThat(after.items().getFirst().snippet()).doesNotContain("secretword");
        var hidden = profiles.getOrCreate(person.getId());
        var visible = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard("secretword", null), Set.of(), hidden.version());
        assertThat(ids("secretword", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard(null, null), Set.of(), visible.version());
        assertThat(ids("secretword", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
    }
    @Test void customOptionRenameRetirementPolicyAndValueClearRefreshBothScopes() {
        User person = simplePerson("Customperson");
        var def = definitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition(true, true, List.of(new CustomFieldDefinitionCommand.Option(null, "Oldchoice", 0, true))));
        UUID option = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(def.getId()).getFirst().getId();
        values.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(def.getId(), option)));
        assertThat(ids("Oldchoice", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
        def = definitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), definition(true, true, List.of(new CustomFieldDefinitionCommand.Option(option, "Newchoice", 0, true))), def.getVersion());
        assertThat(ids("Oldchoice", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
        // Custom privacy command is delivered in Task 5. Seed its current persisted representation here.
        jdbc.update("INSERT INTO person_field_visibility(id,person_id,field_definition_id,visibility) VALUES (?,?,?,'HIDDEN_FROM_DIRECTORY')", UUID.randomUUID(), person.getId(), def.getId());
        def = definitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), definition(true, false, List.of(new CustomFieldDefinitionCommand.Option(option, "Newchoice", 0, true))), def.getVersion());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
        def = definitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), definition(true, false, List.of(new CustomFieldDefinitionCommand.Option(option, "Newchoice", 0, false))), def.getVersion());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        def = definitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), definition(true, false, List.of(new CustomFieldDefinitionCommand.Option(option, "Newchoice", 0, true))), def.getVersion());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.DIRECTORY)).contains(person.getId());
        def = definitions.deactivate(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), def.getVersion());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        def = definitions.activate(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), def.getId(), def.getVersion());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.ADMIN)).contains(person.getId());
        values.replaceAllValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of());
        assertThat(ids("Newchoice", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
    }
    @Test void structuralMutationsRefreshManagerDependentsAndDeletionRemovesProjection() {
        UUID role = roles.create(administrator(), "Oldrole").getId(), team = teams.create(administrator(), "Oldteam", "#ffffff").getId();
        User manager = person("Oldboss", "manager@example.test", null, role, team);
        User child = person("Childword", "child@example.test", manager.getPositionId(), role, team);
        users.replace(administrator(), manager.getId(), new UserCommand("Newboss", "manager@example.test", manager.getPositionId(), null, Set.of(UserRole.USER)));
        assertThat(ids("Oldboss", DirectorySearchDocument.Scope.DIRECTORY)).isEmpty();
        assertThat(ids("Newboss", DirectorySearchDocument.Scope.DIRECTORY)).contains(child.getId());
        teams.replace(administrator(), team, "Newteam", "#ffffff"); roles.replace(administrator(), role, "Newrole");
        assertThat(ids("Newteam Newrole", DirectorySearchDocument.Scope.DIRECTORY)).contains(child.getId());
        UUID vacancy = positions.create(administrator(), new PositionCommand(null, team, role)).getId();
        users.assignPosition(administrator(), manager.getId(), vacancy);
        assertThat(ids("Newboss", DirectorySearchDocument.Scope.DIRECTORY)).doesNotContain(child.getId());
        positions.replace(administrator(), child.getPositionId(), new PositionCommand(vacancy, team, role));
        assertThat(ids("Newboss", DirectorySearchDocument.Scope.DIRECTORY)).contains(child.getId());
        users.delete(administrator(), manager.getId());
        assertThat(ids("Newboss", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM directory_person_search", Integer.class)).isEqualTo(1);
    }
    @Test void provisioningEmailSynchronizationAndProfileCompletionRefreshTheDocument() {
        var user = provisioning.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example.test", "subject", "before@example.test", true, "Provisionword", null, null));
        assertThat(ids("before@example.test", DirectorySearchDocument.Scope.DIRECTORY)).contains(user.getId());
        provisioning.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example.test", "subject", "after@example.test", true, "Ignored", null, null));
        assertThat(ids("before@example.test", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        assertThat(ids("after@example.test", DirectorySearchDocument.Scope.DIRECTORY)).contains(user.getId());
        UUID role = roles.create(administrator(), "Completerole").getId();
        identityProfiles.update(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), new UserProfileCommand("Completedword", null, null, role));
        assertThat(ids("Completedword Completerole", DirectorySearchDocument.Scope.DIRECTORY)).contains(user.getId());
    }
    @Test void noOpProfileAndStructuralWritesDoNotRewriteProjectionOrAdvanceRevision() {
        UUID role = roles.create(administrator(), "Engineer").getId(), team = teams.create(administrator(), "Platform", "#ffffff").getId();
        var person = person("Noopword", "noop@example.test", null, role, team);
        var profile = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard("prose", null), Set.of(), 0);
        long revision = jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class);
        String version = jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId());
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard("prose", null), Set.of(), profile.version());
        users.assignPosition(administrator(), person.getId(), person.getPositionId());
        positions.replace(administrator(), person.getPositionId(), new PositionCommand(null, team, role));
        teams.replace(administrator(), team, "Platform", "#ffffff"); roles.replace(administrator(), role, "Engineer");
        assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(revision);
        assertThat(jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId())).isEqualTo(version);
    }
    @Test void nullIdLinkReplacementChangesIdentityAndRevisionButOwnedIdNoopPreservesProjection() {
        UUID role = roles.create(administrator(), "Engineer").getId();
        var person = person("Linkword", "link@example.test", null, role, null);
        var newLink = new StandardProfileCommand(null, null, null, null, null, null, null,
            List.of(), List.of(), List.of(new StandardProfileCommand.Link(null, ProfileLinkType.OTHER,
                "Portfolio", "https://example.test/portfolio")));
        long initialRevision = jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class);
        var first = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), newLink, Set.of(), 0);
        String firstProjectionVersion = jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId());
        var second = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), newLink, Set.of(), first.version());

        assertThat(second.links().getFirst().id()).isNotEqualTo(first.links().getFirst().id());
        assertThat(second.version()).isGreaterThan(first.version());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_profile_link WHERE id=?", Long.class, first.links().getFirst().id())).isZero();
        assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(initialRevision + 2);
        String secondProjectionVersion = jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId());
        // Link identity changes do not change searchable content; refresh avoids an equal projection rewrite.
        assertThat(secondProjectionVersion).isEqualTo(firstProjectionVersion);

        var retained = new StandardProfileCommand(null, null, null, null, null, null, null,
            List.of(), List.of(), List.of(new StandardProfileCommand.Link(second.links().getFirst().id(),
                ProfileLinkType.OTHER, "Portfolio", "https://example.test/portfolio")));
        var unchanged = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), retained, Set.of(), second.version());

        assertThat(unchanged).isEqualTo(second);
        assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(initialRevision + 2);
        assertThat(jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId())).isEqualTo(secondProjectionVersion);
    }
    @Test void expertiseOnlyWritesCommitProfileRevisionAndBothSearchScopesAtomically() throws Exception {
        var person = simplePerson("Expertiseperson");
        var initial = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), new StandardProfileCommand(null, null, null, null, null, null, null,
            List.of(), List.of(), List.of(new StandardProfileCommand.Link(null, ProfileLinkType.OTHER,
                "Portfolio", "https://example.test/portfolio"))), Set.of(), 0);
        var ownedLinks = List.of(new StandardProfileCommand.Link(initial.links().getFirst().id(), ProfileLinkType.OTHER,
            " Portfolio ", "https://example.test/portfolio"));
        var current = initial;
        for (List<String> next : List.of(List.of("Architectureword", "Deliveryword"),
                List.of("Strategyword", "Mentoringword"), List.<String>of())) {
            var before = current;
            long revision = jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class);
            String projectionVersion = jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId());
            CountDownLatch written = new CountDownLatch(1), commit = new CountDownLatch(1);
            try (var executor = Executors.newSingleThreadExecutor()) {
                Future<PersonProfileSnapshot> writer = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
                    var result = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), expertise(next, ownedLinks), Set.of(), before.version());
                    written.countDown();
                    try { if (!commit.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out"); }
                    catch (InterruptedException ex) { throw new RuntimeException(ex); }
                    return result;
                }));
                try {
                    assertThat(written.await(20, TimeUnit.SECONDS)).isTrue();
                    assertThat(jdbc.queryForList("SELECT value FROM person_profile_expertise WHERE person_id=? ORDER BY display_order", String.class, person.getId())).isEqualTo(before.expertise());
                    assertThat(jdbc.queryForObject("SELECT row_version FROM person_profile WHERE person_id=?", Long.class, person.getId())).isEqualTo(before.version());
                    assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(revision);
                    assertThat(jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId())).isEqualTo(projectionVersion);
                    assertExpertiseSearch(person.getId(), before.expertise());
                } finally { commit.countDown(); }
                current = writer.get(20, TimeUnit.SECONDS);
            }
            assertThat(current.expertise()).isEqualTo(next);
            assertThat(current.version()).isGreaterThan(before.version());
            assertThat(profiles.getOrCreate(person.getId())).isEqualTo(current);
            assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(revision + 1);
            String committedProjectionVersion = jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId());
            assertThat(committedProjectionVersion).isNotEqualTo(projectionVersion);
            assertExpertiseSearch(person.getId(), next);

            var normalizedNoop = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),
                expertise(next.stream().map(value -> " " + value + " ").toList(), ownedLinks), Set.of(), current.version());
            assertThat(normalizedNoop).isEqualTo(current);
            assertThat(jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class)).isEqualTo(revision + 1);
            assertThat(jdbc.queryForObject("SELECT xmin::text FROM directory_person_search WHERE person_id=?", String.class, person.getId())).isEqualTo(committedProjectionVersion);
        }
    }
    private void assertExpertiseSearch(UUID personId, List<String> expected) {
        for (var scope : DirectorySearchDocument.Scope.values()) {
            for (String term : List.of("Architectureword", "Deliveryword", "Strategyword", "Mentoringword")) {
                if (expected.contains(term)) assertThat(ids(term, scope)).as("%s %s", scope, term).containsExactly(personId);
                else assertThat(ids(term, scope)).as("%s %s", scope, term).doesNotContain(personId);
            }
        }
    }
    private StandardProfileCommand expertise(List<String> expertise, List<StandardProfileCommand.Link> links) {
        return new StandardProfileCommand(null, null, null, null, null, null, null, List.of(), expertise, links);
    }
    @Test void stablePagingAndHiddenTermsCannotBoostRankOrLeakThroughSnippets() {
        UUID role = roles.create(administrator(), "Engineer").getId();
        User first = person("Sameword", "first@example.test", null, role, null);
        User second = person("Sameword", "second@example.test", null, role, null);
        var profile = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), second.getId(), standard("Sameword Sameword secretword", null), Set.of(SystemProfileField.RESPONSIBILITIES.id()), 0);
        var page = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Sameword",0,1));
        var next = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Sameword",1,1));
        assertThat(page.total()).isEqualTo(2); assertThat(page.items()).hasSize(1);
        assertThat(page.items().getFirst().personId()).isEqualTo(first.getId());
        assertThat(next.items().getFirst().personId()).isEqualTo(second.getId());
        assertThat(next.items().getFirst().rank()).isEqualTo(page.items().getFirst().rank());
        assertThat(next.items().getFirst().snippet()).doesNotContain("secretword");
        assertThat(search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Sameword",100,25)).total()).isEqualTo(2);
        assertThat(ids("! | & :* ' \\ ()", DirectorySearchDocument.Scope.DIRECTORY)).isEmpty();
        assertThat(ids("sameword missingword", DirectorySearchDocument.Scope.DIRECTORY)).isEmpty();
        var tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(status -> { profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), second.getId(), standard("rollbackword",null),Set.of(),profile.version()); status.setRollbackOnly(); });
        assertThat(ids("rollbackword", DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        assertThat(ids("secretword", DirectorySearchDocument.Scope.ADMIN)).contains(second.getId());
    }
    @Test void queryAndDocumentUseTheSameUnicodeCaseFolding() {
        User person = person("İpek", "unicode@example.test", null, roles.create(administrator(), "Engineer").getId(), null);
        assertThat(ids("İpek", DirectorySearchDocument.Scope.DIRECTORY)).containsExactly(person.getId());
        assertThat(ids("İPEK", DirectorySearchDocument.Scope.DIRECTORY)).containsExactly(person.getId());
    }
    @Test void analyzerWordsSurviveOversizedTokenBoundariesAndRespectPrivacy() {
        User person = simplePerson("Boundaryperson");
        String prose = "a".repeat(250) + "-needle-" + "b".repeat(1300);
        var profile = profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard(prose, null), Set.of(), 0);
        var visible = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("needle", 0, 25));
        assertThat(visible.items()).extracting(DirectorySearchDocument::personId).containsExactly(person.getId());
        assertThat(visible.items().getFirst().snippet()).contains("needle");
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard(prose, null), Set.of(SystemProfileField.RESPONSIBILITIES.id()), profile.version());
        var hidden = search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("needle", 0, 25));
        assertThat(hidden.items()).isEmpty(); assertThat(hidden.total()).isZero();
        var admin = search.search(DirectorySearchDocument.Scope.ADMIN, DirectorySearchQuery.of("needle", 0, 25));
        assertThat(admin.items()).extracting(DirectorySearchDocument::personId).containsExactly(person.getId());
        assertThat(admin.items().getFirst().snippet()).contains("needle");
        assertThat(search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("Boundaryperson", 0, 25))
            .items().getFirst().snippet()).doesNotContain("needle");
        var hiddenProfile = profiles.getOrCreate(person.getId());
        String unicode = "漢".repeat(250) + "-uniqueword-" + "語".repeat(1300);
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), standard(unicode, null), Set.of(), hiddenProfile.version());
        assertThat(ids("uniqueword", DirectorySearchDocument.Scope.DIRECTORY)).containsExactly(person.getId());
        assertThat(search.search(DirectorySearchDocument.Scope.DIRECTORY, DirectorySearchQuery.of("uniqueword", 0, 25))
            .items().getFirst().snippet()).contains("uniqueword");
    }
    @Test void legalLongUnicodeTextIsNotDroppedByPostgresLexemeLimit() {
        User person = simplePerson("Longtokenword");
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),standard("漢".repeat(2000),null),Set.of(),0);
        assertThat(ids("漢".repeat(20),DirectorySearchDocument.Scope.DIRECTORY)).containsExactly(person.getId());
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).contains("漢".repeat(2000));
    }
    @Test void maximumLegalChoicePayloadRemainsSearchableAcrossChunksWithoutTruncation() {
        User person = simplePerson("Maximumword");
        jdbc.execute("INSERT INTO profile_field_definition(id,stable_key,origin,custom_field_type,label,display_section,display_order,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked) "
            + "SELECT md5('def'||n)::uuid,'field'||n,'CUSTOM','MULTI_SELECT','Field '||n,'PROFILE',n,true,true,true,false,false FROM generate_series(1,100) n");
        jdbc.execute("INSERT INTO profile_field_option(id,definition_id,label,display_order) SELECT md5('opt'||n||'x'||m)::uuid,md5('def'||n)::uuid,"
            + "lpad(((n-1)*50+m)::text,10,'0') || repeat('漢',190),m FROM generate_series(1,100) n CROSS JOIN generate_series(1,50) m");
        jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type) SELECT md5('value'||n)::uuid,?,md5('def'||n)::uuid,'MULTI_SELECT' FROM generate_series(1,100) n",person.getId());
        jdbc.execute("INSERT INTO person_custom_field_value_option(id,value_id,definition_id,option_id) SELECT md5('selection'||n||'x'||m)::uuid,md5('value'||n)::uuid,md5('def'||n)::uuid,md5('opt'||n||'x'||m)::uuid FROM generate_series(1,100) n CROSS JOIN generate_series(1,50) m");
        profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),standard("sentinelword",null),Set.of(),0);
        assertThat(ids("0000000001 0000005000 sentinelword",DirectorySearchDocument.Scope.DIRECTORY)).containsExactly(person.getId());
        assertThat(jdbc.queryForObject("SELECT octet_length(admin_text) FROM directory_person_search WHERE person_id=?",Integer.class,person.getId())).isGreaterThan(2_900_000);
        assertThat(jdbc.queryForObject("SELECT max(pg_column_size(document)) FROM directory_person_search_chunk",Integer.class)).isLessThan(1_048_575);
        users.delete(administrator(),person.getId());
        assertThat(ids("Maximumword",DirectorySearchDocument.Scope.ADMIN)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user WHERE id=?",Long.class,person.getId())).isZero();
    }
    private User simplePerson(String name) { return person(name, name.toLowerCase()+"@example.test", null, roles.create(administrator(), "Engineer").getId(), null); }
    private User person(String name, String email, UUID manager, UUID role, UUID team) {
        return users.create(administrator(), new UserCommand(name,email,positions.create(administrator(), new PositionCommand(manager,team,role)).getId(),null,Set.of(UserRole.USER)));
    }
    private List<UUID> ids(String term, DirectorySearchDocument.Scope scope) {
        return search.search(scope, DirectorySearchQuery.of(term,0,100)).items().stream().map(DirectorySearchDocument::personId).toList();
    }
    private StandardProfileCommand standard(String prose, String phone) {
        return new StandardProfileCommand(null,null,null,null,phone,null,prose,List.of("skillword"),List.of("expertword"),
            List.of());
    }
    private CustomFieldDefinitionCommand definition(boolean active, boolean hideable, List<CustomFieldDefinitionCommand.Option> options) {
        return new CustomFieldDefinitionCommand("choice",CustomFieldType.SINGLE_SELECT,"Choice",null,"PROFILE",0,active,hideable,options);
    }
}

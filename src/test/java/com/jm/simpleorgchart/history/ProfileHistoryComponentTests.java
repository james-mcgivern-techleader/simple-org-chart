package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.team.TeamService;

@SpringBootTest
@ConfiguredApplicationTest
class ProfileHistoryComponentTests extends PostgresIntegrationTest {
    @Autowired PersonProfileService profiles;
    @Autowired CustomProfileValueService values;
    @Autowired CustomFieldDefinitionService fields;
    @Autowired ProfilePhotoService photos;
    @Autowired OrganisationHistoryBlobStore blobs;
    @Autowired OrganisationHistoryStateReader reader;
    @Autowired OrganisationHistoryStore store;
    @Autowired UserRepository users;
    @Autowired UserService people;
    @Autowired TeamService teams;
    @Autowired UserProfileService selfProfiles;
    @Autowired com.jm.simpleorgchart.jobrole.JobRoleService roles;
    @Autowired com.jm.simpleorgchart.auth.AuthenticatedUserService authentication;
    @Autowired AdminPersonProfileService adminProfiles;
    @Autowired ProfileFieldDefinitionRepository definitions;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    User person;OrganisationChangeContext context;
    final OrganisationHistoryEventCodec codec=new OrganisationHistoryEventCodec();
    @BeforeEach void prepare() {
        jdbc.update("delete from app_user");jdbc.update("update org_position set manager_position_id=null");jdbc.update("delete from org_position");
        jdbc.update("delete from team");jdbc.update("delete from job_role");jdbc.update("delete from profile_field_option");jdbc.update("delete from profile_field_definition where origin='CUSTOM'");
        person=users.saveAndFlush(User.provision("Profile Person",EmailAddress.of("profile@example.com"),Set.of(UserRole.USER,UserRole.ADMIN)));
        context=new OrganisationChangeContext(new OrganisationChangeActor(person.getId(),person.getFullName()),OrganisationChangeSource.SELF_SERVICE_EDIT,null,null,null,null);
    }
    StandardProfileCommand standard(String location) {return new StandardProfileCommand(null,null,location,null,null,null,null,List.of("Java","Design"),List.of(),List.of());}
    List<OrganisationHistoryEvent> events() {return store.findEvents(store.pageBeforeRevision(null,1).getFirst().id()).stream().map(codec::decode).toList();}
    List<String> types() {return events().stream().map(OrganisationHistoryEvent::stableType).toList();}
    long revision() {return jdbc.queryForObject("select organisation_revision from application_setup",Long.class);}
    void parity(OrganisationHistoryState before) {var after=reader.readCurrent();var replay=before;for(var e:events())replay=new OrganisationHistoryReducer().apply(replay,e);assertThat(replay).isEqualTo(after);var reversed=after;for(var e:events().reversed())reversed=new OrganisationHistoryReducer().apply(reversed,e.inverse());assertThat(reversed).isEqualTo(before);assertThat(store.loadCursor().orElseThrow().revision()).isEqualTo(revision());}
    @Test void standardAndVisibilityAreReversibleAndMixedCommandsKeepCursorAligned() {
        teams.create(context,"Before profile","#654321");
        var before=reader.readCurrent();profiles.replaceStandard(context,person.getId(),standard("London"),Set.of(SystemProfileField.LOCATION.id()),0);
        assertThat(types()).containsExactly("profile.standard-replaced","profile.field-visibility-changed");parity(before);
        assertThat(store.pageBeforeRevision(null,1).getFirst().source()).isEqualTo(OrganisationChangeSource.SELF_SERVICE_EDIT);
        assertThat(store.pageBeforeRevision(null,1).getFirst().actorId()).isEqualTo(person.getId());
        var current=profiles.read(person.getId());long revision=revision();profiles.replaceStandard(context,person.getId(),standard("London"),Set.of(SystemProfileField.LOCATION.id()),current.version());assertThat(revision()).isEqualTo(revision);
        teams.create(context,"After profile","#123456");assertThat(store.loadCursor().orElseThrow().revision()).isEqualTo(revision+1);
    }
    @Test void readsDoNotMaterializeProfilesAndFirstCompletionRecordsOnboarding() {
        var beforeRead=reader.readCurrent();selfProfiles.get(person.getId());profiles.getOrCreate(person.getId());
        assertThat(reader.readCurrent()).isEqualTo(beforeRead);assertThat(revision()).isZero();
        var role=roles.create(context,"Engineer");var before=reader.readCurrent();
        selfProfiles.update(context,person.getId(),new UserProfileCommand("Profile Person",null,null,role.getId(),null));
        assertThat(types()).containsExactly("position.created","person.position-changed","person.onboarding-changed");parity(before);
        var event=events().getLast();assertThat(codec.decode(codec.encode(event.inverse()))).isEqualTo(event.inverse());assertThat(event.inverse().inverse()).isEqualTo(event);
        var json=codec.encode(event);assertThatThrownBy(()->codec.decode(new EncodedHistoryEvent(json.stableType(),json.schemaVersion(),json.payload().replace("\"current\":","\"unknown\":0,\"current\":")))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void customValuesAndDefinitionLifecycleRetainArchivedPrivacyAndOptionOrder() {
        var d=fields.create(context,new CustomFieldDefinitionCommand("choice",CustomFieldType.MULTI_SELECT,"Choice",null,"custom",0,true,true,List.of()));
        assertThat(types()).containsExactly("profile-field.created");
        var command=new CustomFieldDefinitionCommand("choice",CustomFieldType.MULTI_SELECT,"Choice",null,"custom",0,true,true,List.of(new CustomFieldDefinitionCommand.Option(null,"First",0,true),new CustomFieldDefinitionCommand.Option(null,"Second",1,true)));
        var before=reader.readCurrent();fields.replace(context,d.getId(),command,d.getVersion());parity(before);
        var definition=reader.readCurrent().fieldDefinitions().stream().filter(f->f.id().equals(d.getId())).findFirst().orElseThrow();var ids=definition.options().stream().sorted(Comparator.comparing(OrganisationHistoryState.FieldOption::displayOrder)).map(OrganisationHistoryState.FieldOption::id).toList();
        before=reader.readCurrent();values.replaceActiveValues(context,person.getId(),List.of(new CustomProfileValueCommand.MultiSelect(d.getId(),ids.reversed())));assertThat(types()).containsExactly("profile.custom-values-changed");parity(before);
        assertThat(events().getFirst().displayArguments()).containsEntry("field."+d.getId()+".label","Choice").containsEntry("option."+ids.getFirst()+".label","First").containsEntry("option."+ids.getLast()+".label","Second");
        var p=profiles.read(person.getId());profiles.replaceDocument(context,person.getId(),standard(null),Set.of(d.getId()),p.version(),Set.of(d.getId()),null);
        var stored=reader.readCurrent().fieldDefinitions().stream().filter(f->f.id().equals(d.getId())).findFirst().orElseThrow();
        long version=jdbc.queryForObject("select row_version from profile_field_definition where id=?",Long.class,d.getId());
        before=reader.readCurrent();fields.deactivate(context,d.getId(),version);assertThat(types()).containsExactly("profile.field-visibility-changed","profile-field.activation-changed");parity(before);
        assertThat(reader.readCurrent().people().getFirst().hiddenFields()).isEmpty();assertThat(reader.readCurrent().people().getFirst().customValues()).isNotEmpty();
        before=reader.readCurrent();values.removeArchivedValues(context,person.getId(),List.of(new ArchivedProfileValueRemoval(d.getId(),null)));parity(before);
        version=jdbc.queryForObject("select row_version from profile_field_definition where id=?",Long.class,d.getId());before=reader.readCurrent();fields.delete(context,d.getId(),version);assertThat(types()).containsExactly("profile-field.option-deleted","profile-field.option-deleted","profile-field.deleted");parity(before);
    }
    CustomFieldDefinitionCommand definitionCommand(ProfileFieldDefinition d,List<CustomFieldDefinitionCommand.Option> options) {return new CustomFieldDefinitionCommand(d.getStableKey(),d.getCustomFieldType(),d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),d.isActive(),d.isUserHideable(),options);}
    @Test void optionLifecycleEmitsSpecificOrderedEventsAndReplaysEveryBoundary() {
        var d=fields.create(context,new CustomFieldDefinitionCommand("lifecycle",CustomFieldType.SINGLE_SELECT,"Lifecycle",null,"CUSTOM",0,true,true,List.of()));
        var before=reader.readCurrent();fields.replace(context,d.getId(),definitionCommand(d,List.of(new CustomFieldDefinitionCommand.Option(null,"Alpha",0,true),new CustomFieldDefinitionCommand.Option(null,"Beta",1,true))),d.getVersion());
        assertThat(types()).containsExactly("profile-field.option-created","profile-field.option-created");parity(before);
        UUID definitionId=d.getId();var snapshot=reader.readCurrent().fieldDefinitions().stream().filter(f->f.id().equals(definitionId)).findFirst().orElseThrow();
        UUID a=snapshot.options().stream().filter(o->o.label().equals("Alpha")).findFirst().orElseThrow().id(),b=snapshot.options().stream().filter(o->o.label().equals("Beta")).findFirst().orElseThrow().id();
        d=definitions.findById(d.getId()).orElseThrow();before=reader.readCurrent();fields.replace(context,d.getId(),definitionCommand(d,List.of(new CustomFieldDefinitionCommand.Option(a,"Renamed",0,true),new CustomFieldDefinitionCommand.Option(b,"Beta",1,true))),d.getVersion());assertThat(types()).containsExactly("profile-field.option-replaced");parity(before);
        d=definitions.findById(d.getId()).orElseThrow();before=reader.readCurrent();fields.replace(context,d.getId(),definitionCommand(d,List.of(new CustomFieldDefinitionCommand.Option(a,"Renamed",1,true),new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))),d.getVersion());assertThat(types()).containsExactly("profile-field.options-reordered","profile-field.options-reordered");parity(before);
        d=definitions.findById(d.getId()).orElseThrow();before=reader.readCurrent();fields.replace(context,d.getId(),definitionCommand(d,List.of(new CustomFieldDefinitionCommand.Option(a,"Renamed",1,false),new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))),d.getVersion());assertThat(types()).containsExactly("profile-field.option-activation-changed");parity(before);
        d=definitions.findById(d.getId()).orElseThrow();before=reader.readCurrent();fields.replace(context,d.getId(),definitionCommand(d,List.of(new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))),d.getVersion());assertThat(types()).containsExactly("profile-field.option-deleted");parity(before);
    }
    @Test void administratorProfileKeepsAttributionAndLinkOrderAndRejectsStaleWrites() {
        var admin=new OrganisationChangeContext(context.actor(),OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);
        var initial=adminProfiles.get(person.getId());var before=reader.readCurrent();
        var command=new StandardProfileCommand(null,null,"London",null,null,null,null,List.of(),List.of(),List.of(new StandardProfileCommand.Link(null,ProfileLinkType.OTHER,"One","https://one.example"),new StandardProfileCommand.Link(null,ProfileLinkType.OTHER,"Two","https://two.example")));
        var result=adminProfiles.replace(admin,person.getId(),new AdminPersonProfileRequest("Renamed","renamed@example.com",null,new ProfileDocumentRequest(command,null,Set.of(SystemProfileField.LOCATION.id())),List.of()),ProfileEtag.of(initial));
        assertThat(types()).containsExactly("person.details-changed","profile.standard-replaced","profile.field-visibility-changed");parity(before);
        assertThat(store.pageBeforeRevision(null,1).getFirst().source()).isEqualTo(OrganisationChangeSource.ADMINISTRATOR_EDIT);
        var links=result.profile().standard().links();var reordered=new StandardProfileCommand(null,null,"London",null,null,null,null,List.of(),List.of(),links.reversed());
        before=reader.readCurrent();adminProfiles.replace(admin,person.getId(),new AdminPersonProfileRequest("Renamed","renamed@example.com",null,new ProfileDocumentRequest(reordered,null,Set.of(SystemProfileField.LOCATION.id())),List.of()),ProfileEtag.of(result));assertThat(types()).containsExactly("profile.standard-replaced");parity(before);
        long revision=revision();assertThatThrownBy(()->adminProfiles.replace(admin,person.getId(),new AdminPersonProfileRequest("Stale","stale@example.com",null,null,List.of()),ProfileEtag.of(initial))).isInstanceOf(ProfileEtag.StaleProfile.class);assertThat(revision()).isEqualTo(revision);
    }
    @Test void photoChangesRetainBothSidesDeduplicateAndRollBack() {
        byte[] first={1,2,3},second={4,5,6};String a=OrganisationHistoryBlobStoreTests.digest(first),b=OrganisationHistoryBlobStoreTests.digest(second);
        var before=reader.readCurrent();photos.replace(context,person.getId(),new ProcessedPhoto(first,a));parity(before);assertThat(types()).endsWith("profile.photo-added");
        long revision=revision();photos.replace(context,person.getId(),new ProcessedPhoto(first,a));assertThat(revision()).isEqualTo(revision);
        before=reader.readCurrent();photos.replace(context,person.getId(),new ProcessedPhoto(second,b));assertThat(types()).containsExactly("profile.photo-replaced");parity(before);assertThat(blobs.require(a)).isEqualTo(first);assertThat(blobs.require(b)).isEqualTo(second);
        before=reader.readCurrent();photos.delete(context,person.getId());assertThat(types()).containsExactly("profile.photo-deleted");parity(before);assertThat(blobs.require(a)).isEqualTo(first);
        var stable=reader.readCurrent();long stableRevision=revision();byte[] third={7,8,9};String c=OrganisationHistoryBlobStoreTests.digest(third);
        assertThatThrownBy(()->new TransactionTemplate(transactions).executeWithoutResult(status->{photos.replace(context,person.getId(),new ProcessedPhoto(third,c));throw new IllegalStateException("abort");})).isInstanceOf(IllegalStateException.class);
        assertThat(reader.readCurrent()).isEqualTo(stable);assertThat(revision()).isEqualTo(stableRevision);assertThatThrownBy(()->blobs.require(c)).isInstanceOf(IllegalStateException.class);
        assertThat(store.findEvents(store.pageBeforeRevision(null,1).getFirst().id()).getFirst().payload()).doesNotContain("image_bytes","bytes");
    }
    @Test void deletingLinkedPersonRetainsAggregateAndBytesWithoutIdentity() {
        var other=users.saveAndFlush(User.provision("Other Admin",EmailAddress.of("other@example.com"),Set.of(UserRole.USER,UserRole.ADMIN)));
        var admin=HistoryTestContexts.administrator(other.getId());
        jdbc.update("insert into user_identity(id,user_id,issuer,subject) values(?,?,?,?)",UUID.randomUUID(),person.getId(),"https://issuer.example","secret-subject");
        var jobRole=roles.create(context,"Retained role");
        selfProfiles.update(context,person.getId(),new UserProfileCommand("Profile Person",null,null,jobRole.getId(),"Retained supplier"));
        var field=fields.create(context,new CustomFieldDefinitionCommand("retained",CustomFieldType.SHORT_TEXT,"Retained field",null,"CUSTOM",0,true,true,List.of()));
        values.replaceActiveValues(context,person.getId(),List.of(new CustomProfileValueCommand.ShortText(field.getId(),"Retained value")));
        profiles.replaceStandard(context,person.getId(),standard("London"),Set.of(),0);
        byte[] bytes={1,2,3};String digest=OrganisationHistoryBlobStoreTests.digest(bytes);photos.replace(context,person.getId(),new ProcessedPhoto(bytes,digest));
        profiles.replaceDocument(context,person.getId(),standard("London"),Set.of(field.getId(),SystemProfileField.PHOTO.id(),SystemProfileField.LOCATION.id()),profiles.read(person.getId()).version(),Set.of(field.getId()),"Retained supplier");
        var before=reader.readCurrent();people.delete(admin,person.getId());parity(before);
        assertThat(types()).endsWith("person.deleted");assertThat(blobs.require(digest)).isEqualTo(bytes);
        assertThat(jdbc.queryForObject("select count(*) from user_identity where user_id=?",Long.class,person.getId())).isZero();
        assertThat(events()).allSatisfy(event->assertThat(codec.encode(event.inverse()).payload()).doesNotContain("issuer","secret-subject"));
        var restored=reader.readCurrent();for(var event:events().reversed())restored=new OrganisationHistoryReducer().apply(restored,event.inverse());
        var recreated=restored.people().stream().filter(p->p.id().equals(person.getId())).findFirst().orElseThrow();
        // A restoration fixture uses only the inverse's organisation aggregate; identity is intentionally absent.
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.update("insert into app_user(id,full_name,email,position_id,supplier_name,onboarding_state) values(?,?,?,?,?,?)",recreated.id(),recreated.fullName(),recreated.email().value(),recreated.positionId(),recreated.supplierName(),recreated.onboardingState().name());
            for(var role:recreated.roles())jdbc.update("insert into app_user_role(user_id,role) values(?,?)",recreated.id(),role.name());
            jdbc.update("insert into person_profile(person_id,location) values(?,?)",recreated.id(),recreated.profile().location());
            for(int i=0;i<recreated.profile().skills().size();i++)jdbc.update("insert into person_profile_skill(person_id,display_order,value) values(?,?,?)",recreated.id(),i,recreated.profile().skills().get(i));
            jdbc.update("insert into person_photo(person_id,image_bytes,digest) values(?,?,?)",recreated.id(),blobs.require(recreated.photo().sha256()),recreated.photo().sha256());
            for(var value:recreated.customValues())jdbc.update("insert into person_custom_field_value(id,person_id,definition_id,custom_value_type,short_text_value) values(?,?,?,?,?)",UUID.randomUUID(),recreated.id(),value.definitionId(),value.type().name(),((CustomProfileValue.ShortText)value).value());
            for(var hidden:recreated.hiddenFields())jdbc.update("insert into person_field_visibility(id,person_id,field_definition_id,visibility) values(?,?,?,'HIDDEN_FROM_DIRECTORY')",UUID.randomUUID(),recreated.id(),hidden.definitionId());
        });
        assertThat(reader.readCurrent()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from user_identity where user_id=?",Long.class,person.getId())).isZero();
        long revision=revision();var linked=authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","new-verified-subject",person.getEmail().value(),true,"Provider",null,null));
        assertThat(linked.getId()).isEqualTo(person.getId());assertThat(revision()).isEqualTo(revision);
        assertThatThrownBy(()->authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","another-subject",person.getEmail().value(),true,"Provider",null,null))).isInstanceOf(com.jm.simpleorgchart.auth.IdentityLinkConflictException.class);
        assertThatThrownBy(()->authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","unverified",person.getEmail().value(),false,"Provider",null,null))).isInstanceOf(com.jm.simpleorgchart.auth.InvalidOidcIdentityException.class);
    }
    @Test void eventInsertFailureRollsBackLivePhotoAndRetainedBlobTogether() {
        byte[] first={1,2,3},second={9,8,7};String a=OrganisationHistoryBlobStoreTests.digest(first),b=OrganisationHistoryBlobStoreTests.digest(second);
        photos.replace(context,person.getId(),new ProcessedPhoto(first,a));var before=reader.readCurrent();long revision=revision();
        assertThatThrownBy(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.execute("alter table organisation_change_event add constraint test_reject_photo_replace check(stable_type <> 'profile.photo-replaced')");
            photos.replace(context,person.getId(),new ProcessedPhoto(second,b));
        })).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(reader.readCurrent()).isEqualTo(before);assertThat(revision()).isEqualTo(revision);
        assertThat(photos.complete(person.getId()).getBytes()).isEqualTo(first);assertThat(blobs.require(a)).isEqualTo(first);
        assertThatThrownBy(()->blobs.require(b)).isInstanceOf(IllegalStateException.class);
        assertThat(store.loadCursor().orElseThrow().revision()).isEqualTo(revision);
    }
    void seedLongText(int count) {
        jdbc.execute("insert into profile_field_definition(id,stable_key,origin,custom_field_type,label,display_section,display_order,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked) "
            + "select md5('long'||n)::uuid,'long'||n,'CUSTOM','LONG_TEXT','Long '||n,'PROFILE',n,true,true,true,false,false from generate_series(1,"+count+") n");
        jdbc.update("update profile_field_definition set active=false where display_order>100 and origin='CUSTOM'");
        jdbc.update("insert into person_custom_field_value(id,person_id,definition_id,custom_value_type,long_text_value) "
            + "select md5('value'||n)::uuid,?,md5('long'||n)::uuid,'LONG_TEXT',repeat('漢',2000) from generate_series(1,"+count+") n",person.getId());
    }
    void boundedEvents() {
        int largest=0;
        for(var event:events()) {
            var encoded=codec.encode(event);assertThat(codec.decode(encoded)).isEqualTo(event);
            int bytes=encoded.payload().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            assertThat(bytes).isLessThanOrEqualTo(OrganisationHistoryEventCodec.MAX_PAYLOAD_BYTES);largest=Math.max(largest,bytes);
            assertThat(codec.decode(codec.encode(event.inverse()))).isEqualTo(event.inverse());
        }
        System.out.println("Largest bounded event UTF-8 bytes: "+largest+" across "+events().size()+" events");
    }
    @Test void maximumLegalMultibyteProfileEditsReplayAndInvertWithinEventBound() {
        seedLongText(100);var before=reader.readCurrent();
        profiles.replaceStandard(context,person.getId(),standard("London"),Set.of(),0);
        parity(before);boundedEvents();
    }
    @Test void archivedValuesDoNotBoundEditsOrCompleteDeletionReconstruction() {
        var other=users.saveAndFlush(User.provision("Other Admin",EmailAddress.of("other@example.com"),Set.of(UserRole.USER,UserRole.ADMIN)));
        jdbc.update("insert into user_identity(id,user_id,issuer,subject) values(?,?,?,?)",UUID.randomUUID(),person.getId(),"https://issuer.example","private-subject");
        byte[] bytes={1,2,3};photos.replace(context,person.getId(),new ProcessedPhoto(bytes,OrganisationHistoryBlobStoreTests.digest(bytes)));
        seedLongText(350);var before=reader.readCurrent();
        profiles.replaceStandard(context,person.getId(),standard("London"),Set.of(),profiles.read(person.getId()).version());parity(before);boundedEvents();
        before=reader.readCurrent();byte[] replacement={4,5,6};photos.replace(context,person.getId(),new ProcessedPhoto(replacement,OrganisationHistoryBlobStoreTests.digest(replacement)));parity(before);boundedEvents();
        before=reader.readCurrent();authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","private-subject","changed@example.com",true,"Provider",null,null));parity(before);boundedEvents();
        var archived=before.fieldDefinitions().stream().filter(d->!d.active()).findFirst().orElseThrow();before=reader.readCurrent();
        values.removeArchivedValues(context,person.getId(),List.of(new ArchivedProfileValueRemoval(archived.id(),null)));parity(before);boundedEvents();
        before=reader.readCurrent();people.delete(HistoryTestContexts.administrator(other.getId()),person.getId());parity(before);boundedEvents();
        assertThat(types().getLast()).isEqualTo("person.deleted");
        assertThat(events()).allSatisfy(event->assertThat(codec.encode(event).payload()).doesNotContain("private-subject","issuer"));
        assertThat(jdbc.queryForObject("select count(*) from user_identity where user_id=?",Long.class,person.getId())).isZero();
    }
    @Test void catalogueChangesForManyPeopleUseOrderedBoundedDependentEvents() {
        var field=fields.create(context,new CustomFieldDefinitionCommand("shared",CustomFieldType.LONG_TEXT,"Shared",null,"PROFILE",0,true,true,List.of()));
        jdbc.execute("insert into app_user(id,full_name,email,onboarding_state) select md5('many'||n)::uuid,'Person '||n,'person'||n||'@example.test','PROVISIONED' from generate_series(1,200) n");
        jdbc.execute("insert into app_user_role(user_id,role) select md5('many'||n)::uuid,'USER' from generate_series(1,200) n");
        jdbc.update("insert into person_custom_field_value(id,person_id,definition_id,custom_value_type,long_text_value) select md5('manyvalue'||n)::uuid,md5('many'||n)::uuid,?,'LONG_TEXT',repeat('漢',2000) from generate_series(1,200) n",field.getId());
        jdbc.update("insert into person_field_visibility(id,person_id,field_definition_id,visibility) select md5('manyhidden'||n)::uuid,md5('many'||n)::uuid,?,'HIDDEN_FROM_DIRECTORY' from generate_series(1,200) n",field.getId());
        var before=reader.readCurrent();fields.deactivate(context,field.getId(),field.getVersion());parity(before);boundedEvents();
        assertThat(types()).hasSize(201).endsWith("profile-field.activation-changed");
        assertThat(types().subList(0,200)).containsOnly("profile.field-visibility-changed");
    }
    @Test void archivedOptionsDoNotBoundCatalogueChangesOrDeletionReconstruction() {
        var field=fields.create(context,new CustomFieldDefinitionCommand("many_options",CustomFieldType.SINGLE_SELECT,"Many options",null,"PROFILE",0,true,true,List.of()));
        jdbc.update("insert into profile_field_option(id,definition_id,label,display_order,active) select md5('archivedopt'||n)::uuid,?,lpad(n::text,10,'0')||repeat('漢',190),n,n<=100 from generate_series(1,2000) n",field.getId());
        var before=reader.readCurrent();var snapshot=before.fieldDefinitions().stream().filter(d->d.id().equals(field.getId())).findFirst().orElseThrow();
        var options=snapshot.options().stream().map(o->new CustomFieldDefinitionCommand.Option(o.id(),o.label(),o.displayOrder(),o.active())).toList();
        fields.replace(context,field.getId(),new CustomFieldDefinitionCommand("many_options",CustomFieldType.SINGLE_SELECT,"Renamed catalogue",null,"PROFILE",0,true,true,options),field.getVersion());parity(before);boundedEvents();
        assertThat(types()).containsExactly("profile-field.replaced");
        before=reader.readCurrent();long version=definitions.findById(field.getId()).orElseThrow().getVersion();fields.delete(context,field.getId(),version);parity(before);boundedEvents();
        assertThat(types()).hasSize(2001).endsWith("profile-field.deleted");
    }
}

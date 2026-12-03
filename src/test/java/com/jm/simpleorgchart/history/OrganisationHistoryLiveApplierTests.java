package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;

class OrganisationHistoryLiveApplierTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryControlService controls;
    @Autowired UserService people;
    @Autowired PositionService positions;
    @Autowired CustomFieldDefinitionService fields;
    @Autowired CustomProfileValueService values;
    @Autowired com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository definitions;
    @Autowired AdminPersonProfileService adminProfiles;
    @Autowired UserProfileService selfProfiles;
    @Autowired com.jm.simpleorgchart.auth.AuthenticatedUserService authentication;
    @Autowired ProfileFieldDefinitionApiService fieldApi;
    final Set<String> appliedTypes=new HashSet<>();
    HistoryControlCommand command(StoredOrganisationChangeSet target,boolean redo){return new HistoryControlCommand(revision(),target.id(),new OrganisationChangeContext(context.actor(),redo?OrganisationChangeSource.REDO:OrganisationChangeSource.UNDO,UUID.randomUUID(),null,null,target.id()),null);}
    void roundTrip(Runnable mutation){var before=current();mutation.run();var target=latest();var original=store.findEvents(target.id()).stream().map(codec::decode).toList();appliedTypes.addAll(original.stream().map(OrganisationHistoryEvent::stableType).toList());var after=current();controls.undoOne(command(target,false));assertThat(current()).isEqualTo(before);assertThat(replay.stateAt(revision())).isEqualTo(before);assertThat(store.findEvents(latest().id()).stream().map(codec::decode).toList()).isEqualTo(original.reversed().stream().map(OrganisationHistoryEvent::inverse).toList());controls.redoOne(command(target,true));assertThat(current()).isEqualTo(after);assertThat(store.findEvents(latest().id()).stream().map(codec::decode).toList()).isEqualTo(original);assertThat(integrity.verifyCurrent().healthy()).isTrue();}
    @Test void everyStructuralFamilyRestoresStableReferencesAndPersonAndPositionEtags() {
        roundTrip(()->teams.create(context,"Team","#123456"));var team=current().teams().getFirst().id();
        roundTrip(()->teams.replace(context,team,"Renamed team","#abcdef"));
        roundTrip(()->roles.create(context,"New role"));var role=current().jobRoles().stream().filter(r->r.name().equals("New role")).findFirst().orElseThrow().id();
        roundTrip(()->roles.replace(context,role,"Renamed role"));
        var ownerPosition=users.findById(owner).orElseThrow().getPositionId();
        roundTrip(()->positions.create(context,new PositionCommand(null,null,role)));var position=current().positions().stream().filter(p->!p.id().equals(ownerPosition)).findFirst().orElseThrow().id();
        roundTrip(()->positions.replace(context,position,new PositionCommand(ownerPosition,team,current().positions().stream().filter(p->p.id().equals(ownerPosition)).findFirst().orElseThrow().jobRoleId())));
        roundTrip(()->authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","new-person","person@example.com",true,"Person",null,null)));
        var person=users.findAll().stream().filter(p->p.getEmail().value().equals("person@example.com")).findFirst().orElseThrow().getId();
        roundTrip(()->selfProfiles.update(context,person,new UserProfileCommand("Person",null,null,role,null)));
        roundTrip(()->people.replace(context,person,new UserCommand("Renamed","renamed@example.com",position,"Supplier",Set.of(UserRole.ADMIN,UserRole.USER))));
        var oldPerson=adminProfiles.get(person);var oldPosition=positions.get(position).getVersion();
        people.delete(context,person);var deletedPerson=latest();controls.undoOne(command(deletedPerson,false));
        assertThat(adminProfiles.get(person).userVersion()).isGreaterThan(oldPerson.userVersion());
        assertThatThrownBy(()->adminProfiles.replace(context,person,new AdminPersonProfileRequest("Stale","renamed@example.com",null,null,List.of()),ProfileEtag.of(oldPerson))).isInstanceOf(ProfileEtag.StaleProfile.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_identity WHERE user_id=?",Long.class,person)).isZero();
        controls.redoOne(command(deletedPerson,true));appliedTypes.add("person.deleted");
        roundTrip(()->positions.delete(context,position));var deletion=store.findChangeSet(latest().redoesChangeSetId()).orElseThrow();controls.undoOne(command(deletion,false));
        assertThat(positions.get(position).getVersion()).isGreaterThan(oldPosition);controls.redoOne(command(deletion,true));
        roundTrip(()->teams.delete(context,team));
        // The onboarding-created position still references this role; remove it in the same ordinary transaction.
        roundTrip(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{
            for(var p:positions.list())if(!p.getId().equals(ownerPosition))positions.delete(context,p.getId());roles.delete(context,role);
        }));
        assertThat(appliedTypes).containsAll(Set.of("person.created","person.deleted","person.details-changed","person.roles-changed","person.position-changed","person.onboarding-changed","position.created","position.deleted","position.manager-changed","position.team-changed","position.job-role-changed","team.created","team.deleted","team.details-changed","job-role.created","job-role.deleted","job-role.renamed"));
    }
    CustomFieldDefinitionCommand fieldCommand(UUID id,List<CustomFieldDefinitionCommand.Option> options){var d=definitions.findById(id).orElseThrow();return new CustomFieldDefinitionCommand(d.getStableKey(),d.getCustomFieldType(),d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),d.isActive(),d.isUserHideable(),options);}
    long fieldVersion(UUID id){return definitions.findById(id).orElseThrow().getVersion();}
    void options(UUID id,List<CustomFieldDefinitionCommand.Option> options){fields.replace(context,id,fieldCommand(id,options),fieldVersion(id));}
    @Test void everyProfileFamilyAndTypedValueRestoresOptionsLinksVisibilityAndPhotoBytes() {
        var standard=new StandardProfileCommand("Preferred","they/them","London","Europe/London","+44 12345","Part time","Build things",List.of("Java","Design"),List.of("Testing"),List.of(new StandardProfileCommand.Link(null,ProfileLinkType.OTHER,"Example","https://example.com")));
        roundTrip(()->profiles.replaceStandard(context,owner,standard,Set.of(SystemProfileField.LOCATION.id()),profiles.read(owner).version()));
        var commands=new ArrayList<CustomProfileValueCommand>();
        for(var type:CustomFieldType.values()){
            UUID[] id={null};roundTrip(()->id[0]=fields.create(context,new CustomFieldDefinitionCommand("custom_"+type.name().toLowerCase(),type,"Field "+type,null,"CUSTOM",0,true,true,List.of())).getId());
            UUID option=null;if(type==CustomFieldType.SINGLE_SELECT||type==CustomFieldType.MULTI_SELECT){roundTrip(()->options(id[0],List.of(new CustomFieldDefinitionCommand.Option(null,"Alpha",0,true),new CustomFieldDefinitionCommand.Option(null,"Beta",1,true))));option=current().fieldDefinitions().stream().filter(d->d.id().equals(id[0])).findFirst().orElseThrow().options().getFirst().id();}
            commands.add(switch(type){
                case SHORT_TEXT->new CustomProfileValueCommand.ShortText(id[0],"Text");case LONG_TEXT->new CustomProfileValueCommand.LongText(id[0],"Long text");
                case DECIMAL->new CustomProfileValueCommand.Decimal(id[0],"123.45");case BOOLEAN->new CustomProfileValueCommand.BooleanValue(id[0],true);
                case DATE->new CustomProfileValueCommand.CalendarDate(id[0],java.time.LocalDate.of(2026,12,3));case HTTPS_URL->new CustomProfileValueCommand.HttpsUrl(id[0],"https://example.com");
                case EMAIL->new CustomProfileValueCommand.Email(id[0],"value@example.com");case PHONE->new CustomProfileValueCommand.Phone(id[0],"+44 12345");
                case SINGLE_SELECT->new CustomProfileValueCommand.SingleSelect(id[0],option);case MULTI_SELECT->new CustomProfileValueCommand.MultiSelect(id[0],List.of(option));
            });
        }
        roundTrip(()->values.replaceActiveValues(context,owner,commands));
        roundTrip(()->values.replaceActiveValues(context,owner,List.of()));
        var d=current().fieldDefinitions().stream().filter(f->f.customFieldType()==CustomFieldType.MULTI_SELECT).findFirst().orElseThrow();UUID a=d.options().stream().filter(o->o.label().equals("Alpha")).findFirst().orElseThrow().id(),b=d.options().stream().filter(o->o.label().equals("Beta")).findFirst().orElseThrow().id();
        roundTrip(()->options(d.id(),List.of(new CustomFieldDefinitionCommand.Option(a,"Renamed",1,true),new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))));
        roundTrip(()->options(d.id(),List.of(new CustomFieldDefinitionCommand.Option(a,"Renamed",1,false),new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))));
        roundTrip(()->options(d.id(),List.of(new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))));
        roundTrip(()->fields.replace(context,d.id(),new CustomFieldDefinitionCommand(d.stableKey(),d.customFieldType(),"Metadata changed","Help","CUSTOM",2,true,true,List.of(new CustomFieldDefinitionCommand.Option(b,"Beta",0,true))),fieldVersion(d.id())));
        roundTrip(()->fields.deactivate(context,d.id(),fieldVersion(d.id())));
        roundTrip(()->fields.delete(context,d.id(),fieldVersion(d.id())));
        byte[] first={1,2,3},second={4,5,6};roundTrip(()->photos.replace(context,owner,new ProcessedPhoto(first,java.util.HexFormat.of().formatHex(sha(first)))));
        roundTrip(()->photos.replace(context,owner,new ProcessedPhoto(second,java.util.HexFormat.of().formatHex(sha(second)))));
        assertThat(photos.complete(owner).getBytes()).isEqualTo(second);roundTrip(()->photos.delete(context,owner));
        assertThat(appliedTypes).containsAll(Set.of("profile.standard-replaced","profile.custom-values-changed","profile.field-visibility-changed","profile-field.created","profile-field.replaced","profile-field.activation-changed","profile-field.deleted","profile-field.option-created","profile-field.option-replaced","profile-field.options-reordered","profile-field.option-activation-changed","profile-field.option-deleted","profile.photo-added","profile.photo-replaced","profile.photo-deleted"));
    }
    @Test void standardProfileAndCatalogueChangesRestoreStableIdsAndVersions() {
        roundTrip(()->location("London"));
        var version=profiles.read(owner).version();roundTrip(()->location("Edinburgh"));assertThat(profiles.read(owner).version()).isGreaterThan(version);
        roundTrip(()->teams.create(context,"Engineering","#123456"));var team=current().teams().getFirst();
        roundTrip(()->teams.replace(context,team.id(),"Delivery","#abcdef"));roundTrip(()->teams.delete(context,team.id()));
    }
    @Test void missingPhotoBlobBlocksBeforeAnyLiveMutation() {
        byte[] bytes={1,2,3};String digest=java.util.HexFormat.of().formatHex(sha(bytes));
        photos.replace(context,owner,new ProcessedPhoto(bytes,digest));photos.delete(context,owner);var target=latest();var before=current();
        jdbc.update("DELETE FROM organisation_history_blob WHERE digest=?",digest);
        assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(RuntimeException.class);
        assertThat(current()).isEqualTo(before);assertThat(revision()).isEqualTo(2);assertThat(latest()).isEqualTo(target);
    }
    @Test void restorationNeverResurrectsDeletedOptimisticVersionsAndFloorsRollback() {
        location("Before");long oldProfile=profiles.read(owner).version();var creation=store.findChangeSetAtRevision(1).orElseThrow();
        controls.undoOne(command(creation,false));controls.redoOne(command(creation,true));
        assertThat(profiles.read(owner).version()).isGreaterThan(oldProfile);
        assertThatThrownBy(()->profiles.replaceStandard(context,owner,new StandardProfileCommand(null,null,"Stale",null,null,null,null,List.of(),List.of(),List.of()),Set.of(),oldProfile)).isInstanceOf(RuntimeException.class);
        var definition=fields.create(context,new CustomFieldDefinitionCommand("versioned",CustomFieldType.SHORT_TEXT,"Versioned",null,"CUSTOM",0,true,true,List.of()));
        long oldField=definition.getVersion();fields.delete(context,definition.getId(),oldField);var deletion=latest();controls.undoOne(command(deletion,false));
        assertThat(definitions.findById(definition.getId()).orElseThrow().getVersion()).isGreaterThan(oldField);
        assertThatThrownBy(()->fields.delete(context,definition.getId(),oldField)).isInstanceOf(RuntimeException.class);
        long floor=jdbc.queryForObject("SELECT deleted_version FROM organisation_history_entity_version WHERE entity_type='profile_field_definition' AND entity_id=?",Long.class,definition.getId());
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{jdbc.update("DELETE FROM profile_field_definition WHERE id=?",definition.getId());throw new IllegalStateException("rollback");})).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT deleted_version FROM organisation_history_entity_version WHERE entity_type='profile_field_definition' AND entity_id=?",Long.class,definition.getId())).isEqualTo(floor);
    }
    @Test void ordinaryFirstWriteAfterHistoryRemovalAlsoUsesDeletedProfileVersionFloor() {
        location("Old");long oldVersion=profiles.read(owner).version();var first=latest();controls.undoOne(command(first,false));
        location("New branch");assertThat(profiles.read(owner).version()).isGreaterThan(oldVersion);
        assertThatThrownBy(()->profiles.replaceStandard(context,owner,new StandardProfileCommand(null,null,"Stale",null,null,null,null,List.of(),List.of(),List.of()),Set.of(),oldVersion)).isInstanceOf(RuntimeException.class);
    }
    @Test void deletedPersonRestoresCompleteFacetsAndAbsentReferencesButNeverOidcIdentity() {
        var role=current().jobRoles().getFirst().id();var position=positions.create(context,new PositionCommand(null,null,role));
        var person=people.create(context,new UserCommand("Complete","complete@example.com",position.getId(),Set.of(UserRole.USER))).getId();
        var field=fields.create(context,new CustomFieldDefinitionCommand("complete",CustomFieldType.SHORT_TEXT,"Complete",null,"CUSTOM",0,true,true,List.of())).getId();
        var standard=new StandardProfileCommand(null,null,"London",null,null,null,null,List.of("Java"),List.of("Testing"),List.of(new StandardProfileCommand.Link(null,ProfileLinkType.OTHER,"Site","https://example.com")));
        profiles.replaceStandard(context,person,standard,Set.of(SystemProfileField.LOCATION.id()),profiles.read(person).version());
        values.replaceActiveValues(context,person,List.of(new CustomProfileValueCommand.ShortText(field,"Value")));
        byte[] bytes={3,2,1};photos.replace(context,person,new ProcessedPhoto(bytes,java.util.HexFormat.of().formatHex(sha(bytes))));
        jdbc.update("INSERT INTO user_identity(id,user_id,issuer,subject) VALUES(?,?,?,?)",UUID.randomUUID(),person,"https://issuer.example","old-subject");
        var old=adminProfiles.get(person);long oldPosition=positions.get(position.getId()).getVersion();
        roundTrip(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{people.delete(context,person);positions.delete(context,position.getId());}));
        var target=store.findChangeSet(latest().redoesChangeSetId()).orElseThrow();controls.undoOne(command(target,false));
        assertThat(adminProfiles.get(person).positionVersion()).isGreaterThan(oldPosition);
        assertThatThrownBy(()->adminProfiles.replace(context,person,new AdminPersonProfileRequest("Stale","complete@example.com",null,null,List.of()),ProfileEtag.of(old))).isInstanceOf(ProfileEtag.StaleProfile.class);
        assertThat(photos.complete(person).getBytes()).isEqualTo(bytes);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_identity WHERE user_id=?",Long.class,person)).isZero();
        long revision=revision();assertThat(authentication.provision(new com.jm.simpleorgchart.auth.OidcIdentity("https://issuer.example","new-subject","complete@example.com",true,"Provider",null,null)).getId()).isEqualTo(person);
        assertThat(revision()).isEqualTo(revision);assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void systemHideabilityAndCustomFieldCatalogueEtagsRemainSafe() {
        var system=fieldApi.list().stream().filter(d->d.id().equals(SystemProfileField.LOCATION.id())).findFirst().orElseThrow();
        var request=new ProfileFieldDefinitionRequest(system.stableKey(),null,system.label(),system.helpText(),system.displaySection(),system.displayOrder(),true,false,true,List.of());
        roundTrip(()->fieldApi.replace(context,system.id(),request,fieldApi.list().stream().filter(d->d.id().equals(system.id())).findFirst().orElseThrow().etag()));
        var changed=fieldApi.list().stream().filter(d->d.id().equals(system.id())).findFirst().orElseThrow();fieldApi.replace(context,system.id(),new ProfileFieldDefinitionRequest(system.stableKey(),null,system.label(),system.helpText(),system.displaySection(),system.displayOrder(),true,system.userHideable(),true,List.of()),changed.etag());
        var created=fields.create(context,new CustomFieldDefinitionCommand("etag",CustomFieldType.SHORT_TEXT,"ETag",null,"CUSTOM",0,true,true,List.of()));
        var old=fieldApi.list().stream().filter(d->d.id().equals(created.getId())).findFirst().orElseThrow();fieldApi.delete(context,old.id(),old.etag());controls.undoOne(command(latest(),false));
        assertThat(fieldApi.list().stream().filter(d->d.id().equals(old.id())).findFirst().orElseThrow().etag()).isNotEqualTo(old.etag());
        assertThatThrownBy(()->fieldApi.delete(context,old.id(),old.etag())).isInstanceOf(RuntimeException.class);
    }
    @Test void completeChangeSetSwapsUniqueCatalogueNamesWithoutTransientConflicts() {
        var a=teams.create(context,"Alpha","#123456");var b=teams.create(context,"Beta","#abcdef");
        var ra=roles.create(context,"Alpha");var rb=roles.create(context,"Beta");
        roundTrip(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{
            teams.replace(context,a.getId(),"Temporary","#123456");teams.replace(context,b.getId(),"Alpha","#abcdef");teams.replace(context,a.getId(),"Beta","#123456");
            roles.replace(context,ra.getId(),"Temporary");roles.replace(context,rb.getId(),"Alpha");roles.replace(context,ra.getId(),"Beta");
        }));
    }
    @Test void completeChangeSetTransfersActiveLabelsBetweenArchivedDefinitionsAndOptions() {
        var a=fields.create(context,new CustomFieldDefinitionCommand("active_a",CustomFieldType.SHORT_TEXT,"Shared",null,"CUSTOM",0,true,true,List.of())).getId();
        var b=fields.create(context,new CustomFieldDefinitionCommand("active_b",CustomFieldType.SHORT_TEXT,"Other",null,"CUSTOM",1,true,true,List.of())).getId();
        fields.replace(context,b,new CustomFieldDefinitionCommand("active_b",CustomFieldType.SHORT_TEXT,"Shared",null,"CUSTOM",1,false,true,List.of()),fieldVersion(b));
        roundTrip(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{fields.deactivate(context,a,fieldVersion(a));fields.activate(context,b,fieldVersion(b));}));
        var select=fields.create(context,new CustomFieldDefinitionCommand("options",CustomFieldType.SINGLE_SELECT,"Options",null,"CUSTOM",0,true,true,List.of(new CustomFieldDefinitionCommand.Option(null,"Shared",0,true),new CustomFieldDefinitionCommand.Option(null,"Shared",1,false)))).getId();
        var all=current().fieldDefinitions().stream().filter(d->d.id().equals(select)).findFirst().orElseThrow().options();var first=all.stream().filter(OrganisationHistoryState.FieldOption::active).findFirst().orElseThrow().id();var second=all.stream().filter(o->!o.active()).findFirst().orElseThrow().id();
        roundTrip(()->options(select,List.of(new CustomFieldDefinitionCommand.Option(first,"Shared",0,false),new CustomFieldDefinitionCommand.Option(second,"Shared",1,true))));
    }
    @Test void undoOfFirstProfileEditDoesNotResurrectTheAbsentDocumentEtag() {
        var absent=adminProfiles.get(owner);location("First edit");var target=latest();controls.undoOne(command(target,false));
        var removed=adminProfiles.get(owner);assertThat(ProfileEtag.of(removed)).isNotEqualTo(ProfileEtag.of(absent));
        assertThatThrownBy(()->adminProfiles.replace(context,owner,new AdminPersonProfileRequest("Replay owner","replay@example.com",null,null,List.of()),ProfileEtag.of(absent))).isInstanceOf(ProfileEtag.StaleProfile.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_profile WHERE person_id=?",Long.class,owner)).isZero();
        location("New ordinary branch");assertThat(profiles.read(owner).version()).isGreaterThan(removed.profile().version());
    }
    @Test void ordinaryStableIdRecreationCanBeUpdatedInTheSamePersistenceContext() {
        var role=current().jobRoles().getFirst().id();var position=positions.create(context,new PositionCommand(null,null,role));long previous=position.getVersion();
        controls.undoOne(command(latest(),false));var manager=users.findById(owner).orElseThrow().getPositionId();
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s->{
            var recreated=positions.createImported(context,position.getId(),new PositionCommand(null,null,role));assertThat(recreated.getVersion()).isGreaterThan(previous);
            positions.replace(context,position.getId(),new PositionCommand(manager,null,role));
        });
        assertThat(positions.get(position.getId()).getManagerPositionId()).isEqualTo(manager);assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void restoringCustomValuesWithoutAStandardProfileDoesNotResurrectDocumentEtags() {
        var field=fields.create(context,new CustomFieldDefinitionCommand("no_profile",CustomFieldType.SHORT_TEXT,"No profile",null,"CUSTOM",0,true,true,List.of())).getId();
        values.replaceActiveValues(context,owner,List.of(new CustomProfileValueCommand.ShortText(field,"Before")));var old=adminProfiles.get(owner);
        values.replaceActiveValues(context,owner,List.of(new CustomProfileValueCommand.ShortText(field,"After")));controls.undoOne(command(latest(),false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_profile WHERE person_id=?",Long.class,owner)).isZero();
        assertThat(ProfileEtag.of(adminProfiles.get(owner))).isNotEqualTo(ProfileEtag.of(old));
        assertThatThrownBy(()->adminProfiles.replace(context,owner,new AdminPersonProfileRequest("Replay owner","replay@example.com",null,null,List.of()),ProfileEtag.of(old))).isInstanceOf(ProfileEtag.StaleProfile.class);
    }
    static byte[] sha(byte[] bytes){try{return java.security.MessageDigest.getInstance("SHA-256").digest(bytes);}catch(Exception e){throw new AssertionError(e);}}
}

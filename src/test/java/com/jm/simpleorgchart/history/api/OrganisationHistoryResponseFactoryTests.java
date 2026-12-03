package com.jm.simpleorgchart.history.api;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.user.*;
import tools.jackson.databind.json.JsonMapper;

class OrganisationHistoryResponseFactoryTests {
    static final UUID PERSON=id(1), POSITION=id(2), FIELD=id(3), OPTION=id(4), BASE=id(5), CHANGE=id(6);
    final OrganisationHistoryResponseFactory factory=new OrganisationHistoryResponseFactory();
    static UUID id(int n){return new UUID(0,n);}
    static HistoryCursor cursor(){return new HistoryCursor(1,CHANGE,null,List.of(CHANGE),List.of());}
    static StoredOrganisationChangeSet set(OrganisationChangeKind kind,OrganisationChangeSource source){return new StoredOrganisationChangeSet(CHANGE,kind==OrganisationChangeKind.BASELINE?0:1,Instant.parse("2026-12-01T12:00:00Z"),PERSON,"Deleted administrator",kind,source,null,null,null,kind==OrganisationChangeKind.BASELINE?null:BASE,kind==OrganisationChangeKind.UNDO?id(7):null,kind==OrganisationChangeKind.REDO?id(7):null,Map.of());}
    static ProfileFieldHistoryEvent.DefinitionSnapshot definition(String label,boolean active){return new ProfileFieldHistoryEvent.DefinitionSnapshot(FIELD,"languages",ProfileFieldOrigin.CUSTOM,null,CustomFieldType.SINGLE_SELECT,label,"Help","Profile",0,active,true,false,false,false,false);}
    static PersonHistoryEvent.PersonShell person(String name,UUID position,Set<UserRole> roles){return new PersonHistoryEvent.PersonShell(PERSON,name,EmailAddress.of("alex@example.com"),position,null,roles,UserOnboardingState.COMPLETE);}
    static Stream<OrganisationHistoryEvent> events(){
        var p=person("Alex Morgan",POSITION,Set.of(UserRole.USER)); var subject=p.subject();
        var pos=new Position(POSITION,id(8),id(9),id(10));
        var labels=Map.of("displayName","Alex Morgan","previousReferenceDisplayName","Product","currentReferenceDisplayName","Platform");
        var field=new HistorySubject("profile-field",FIELD,"Languages");var option=new FieldOption(OPTION,"English",0,true);
        var photo=new ProfilePhotoHistoryEvent.PhotoReference(new PhotoDigest("a".repeat(64)),123);
        var nextPhoto=new ProfilePhotoHistoryEvent.PhotoReference(new PhotoDigest("b".repeat(64)),456);
        return Stream.of(
            new PersonHistoryEvent.Created(p,Map.of()),new PersonHistoryEvent.Deleted(p,Map.of()),
            new PersonHistoryEvent.DetailsChanged(p,person("Alex Smith",POSITION,p.roles()),Map.of()),
            new PersonHistoryEvent.RolesChanged(p,person(p.fullName(),POSITION,Set.of(UserRole.USER,UserRole.ADMIN)),Map.of()),
            new PersonHistoryEvent.PositionChanged(p,person(p.fullName(),id(11),p.roles()),labels),
            new PersonHistoryEvent.OnboardingChanged(subject,UserOnboardingState.PROVISIONED,UserOnboardingState.COMPLETE,Map.of()),
            new PositionHistoryEvent.Created(pos,labels),new PositionHistoryEvent.Deleted(pos,labels),
            new PositionHistoryEvent.ManagerChanged(pos,new Position(POSITION,id(11),id(9),id(10)),labels),
            new PositionHistoryEvent.TeamChanged(pos,new Position(POSITION,id(8),id(11),id(10)),labels),
            new PositionHistoryEvent.JobRoleChanged(pos,new Position(POSITION,id(8),id(9),id(11)),labels),
            new TeamHistoryEvent.Created(new Team(id(9),"Product","#123456"),Map.of()),
            new TeamHistoryEvent.Deleted(new Team(id(9),"Product","#123456"),Map.of()),
            new TeamHistoryEvent.DetailsChanged(new Team(id(9),"Product","#123456"),new Team(id(9),"Platform","#654321"),Map.of()),
            new JobRoleHistoryEvent.Created(new JobRole(id(10),"Engineer"),Map.of()),
            new JobRoleHistoryEvent.Deleted(new JobRole(id(10),"Engineer"),Map.of()),
            new JobRoleHistoryEvent.Renamed(new JobRole(id(10),"Engineer"),new JobRole(id(10),"Lead"),Map.of()),
            new ProfileHistoryEvent.StandardReplaced(subject,null,new StandardProfile("Al","they/them","London","Europe/London","123","123","Hybrid","Build",List.of("Java"),List.of("Design"),List.of()),Map.of()),
            new ProfileHistoryEvent.CustomValuesChanged(subject,FIELD,new CustomProfileValue.SingleSelect(FIELD,OPTION),null,Map.of("field."+FIELD+".label","Languages","option."+OPTION+".label","English")),
            new ProfileHistoryEvent.FieldVisibilityChanged(subject,FIELD,false,true,Map.of("field."+FIELD+".label","Languages")),
            new ProfileFieldHistoryEvent.DefinitionCreated(definition("Languages",true),Map.of()),
            new ProfileFieldHistoryEvent.DefinitionDeleted(definition("Languages",true),Map.of()),
            new ProfileFieldHistoryEvent.DefinitionReplaced(definition("Languages",true),definition("Spoken languages",true),Map.of()),
            new ProfileFieldHistoryEvent.DefinitionActivationChanged(definition("Languages",true),definition("Languages",false),Map.of()),
            new ProfileFieldHistoryEvent.OptionCreated(field,option,Map.of()),new ProfileFieldHistoryEvent.OptionDeleted(field,option,Map.of()),
            new ProfileFieldHistoryEvent.OptionReplaced(field,option,new FieldOption(OPTION,"British English",0,true),Map.of()),
            new ProfileFieldHistoryEvent.OptionActivationChanged(field,option,new FieldOption(OPTION,"English",0,false),Map.of()),
            new ProfileFieldHistoryEvent.OptionsReordered(field,option,new FieldOption(OPTION,"English",1,true),Map.of()),
            new ProfilePhotoHistoryEvent.Added(subject,photo,Map.of()),new ProfilePhotoHistoryEvent.Replaced(subject,photo,nextPhoto,Map.of()),new ProfilePhotoHistoryEvent.Deleted(subject,photo,Map.of()));
    }
    @ParameterizedTest @MethodSource("events")
    void everyVersionOneEventHasHumanAndStructuredProjection(OrganisationHistoryEvent event){
        var result=factory.event(0,event,HistoryReferenceLabels.empty());
        assertThat(result.sequence()).isZero();assertThat(result.eventType()).isEqualTo(event.stableType());
        assertThat(result.subject().id()).isEqualTo(event.subject().id());
        assertThat(result.prose()).contains(event.subject().displayName());assertThat(result.changes()).isNotEmpty();
        assertThat(result.changes()).allSatisfy(change->{assertThat(change.field()).isNotBlank();assertThat(change.label()).isNotBlank();assertThat(change.previous()).isNotNull();assertThat(change.current()).isNotNull();});
        var inverse=factory.event(1,event.inverse(),HistoryReferenceLabels.empty());
        assertThat(inverse.changes()).hasSameSizeAs(result.changes());
        for(int i=0;i<result.changes().size();i++){assertThat(inverse.changes().get(i).previous()).isEqualTo(result.changes().get(i).current());assertThat(inverse.changes().get(i).current()).isEqualTo(result.changes().get(i).previous());}
        String json=JsonMapper.builder().build().writeValueAsString(result);
        assertThat(json).doesNotContain("processedByteSize","sha256","issuer","idToken","payload", "a".repeat(64),"b".repeat(64));
    }
    @Test void fixtureCoversEverySealedEventRecord(){
        Set<Class<?>> records=new HashSet<>();for(Class<?> family:List.of(PersonHistoryEvent.class,PositionHistoryEvent.class,TeamHistoryEvent.class,JobRoleHistoryEvent.class,ProfileHistoryEvent.class,ProfileFieldHistoryEvent.class,ProfilePhotoHistoryEvent.class))records.addAll(Arrays.asList(family.getPermittedSubclasses()));
        assertThat(events().map(Object::getClass).collect(java.util.stream.Collectors.toSet())).containsExactlyInAnyOrderElementsOf(records);
    }
    record OptionCase(OrganisationHistoryEvent event,FieldOption before,FieldOption after,String action) {}
    static Stream<OptionCase> optionLifecycleCases(){
        var field=new HistorySubject("profile-field",FIELD,"Languages");
        return Stream.of(new FieldOption(OPTION,"English",0,true),new FieldOption(id(40),"French",1,true)).flatMap(option->{
            var renamed=new FieldOption(option.id(),"Historical "+option.label(),option.displayOrder(),true);
            var archived=new FieldOption(option.id(),option.label(),option.displayOrder(),false);
            var reordered=new FieldOption(option.id(),option.label(),option.displayOrder()+2,true);
            return Stream.of(
                new OptionCase(new ProfileFieldHistoryEvent.OptionCreated(field,option,Map.of()),null,option,"was created"),
                new OptionCase(new ProfileFieldHistoryEvent.OptionDeleted(field,option,Map.of()),option,null,"was deleted"),
                new OptionCase(new ProfileFieldHistoryEvent.OptionReplaced(field,option,renamed,Map.of()),option,renamed,"label changed from "+option.label()+" to "+renamed.label()),
                new OptionCase(new ProfileFieldHistoryEvent.OptionActivationChanged(field,option,archived,Map.of()),option,archived,"status changed from Active to Archived"),
                new OptionCase(new ProfileFieldHistoryEvent.OptionsReordered(field,option,reordered,Map.of()),option,reordered,"order changed from "+option.displayOrder()+" to "+reordered.displayOrder())
            );
        });
    }
    @ParameterizedTest @MethodSource("optionLifecycleCases")
    void optionLifecycleIdentifiesEachOptionAndPreservesHistoricalSidesInItsInverse(OptionCase scenario){
        // An unrelated later catalogue must never overwrite the event's captured option labels.
        var setup=new CompletedSetup(PERSON,id(10),null);
        var later=new OrganisationHistoryState(setup,List.of(),List.of(),List.of(),List.of(),List.of(definition("Later field",true).withOptions(List.of(new FieldOption(OPTION,"Later renamed option",0,true)))));
        var deleted=new OrganisationHistoryState(setup,List.of(),List.of(),List.of(),List.of(),List.of());
        var labels=HistoryReferenceLabels.of(later,deleted);
        var forward=factory.event(0,scenario.event(),labels);
        assertOptionIdentity(forward,scenario.before(),scenario.after());
        assertThat(forward.prose()).contains(scenario.action()).doesNotContain("Later renamed option","Later field");
        var inverse=factory.event(0,scenario.event().inverse(),labels);
        assertOptionIdentity(inverse,scenario.after(),scenario.before());
        for(int i=0;i<forward.changes().size();i++){
            assertThat(inverse.changes().get(i).previous()).isEqualTo(forward.changes().get(i).current());
            assertThat(inverse.changes().get(i).current()).isEqualTo(forward.changes().get(i).previous());
        }
        if(scenario.before()==null)assertThat(inverse.prose()).contains("was deleted");
        else if(scenario.after()==null)assertThat(inverse.prose()).contains("was created");
        else if(!scenario.before().label().equals(scenario.after().label()))assertThat(inverse.prose()).contains("label changed from "+scenario.after().label()+" to "+scenario.before().label());
        else if(scenario.before().active()!=scenario.after().active())assertThat(inverse.prose()).contains("status changed from Archived to Active");
        else assertThat(inverse.prose()).contains("order changed from "+scenario.after().displayOrder()+" to "+scenario.before().displayOrder());
    }
    private static void assertOptionIdentity(HistoryDetailResponse.Event event,FieldOption before,FieldOption after){
        var identity=event.changes().stream().filter(c->c.field().equals("option")).findFirst();
        assertThat(identity).as("typed option identity for %s",event.eventType()).isPresent();
        assertThat(identity.orElseThrow().previous().references()).containsExactlyElementsOf(before==null?List.of():List.of(new HistoryReferenceResponse("option",before.id(),before.label())));
        assertThat(identity.orElseThrow().current().references()).containsExactlyElementsOf(after==null?List.of():List.of(new HistoryReferenceResponse("option",after.id(),after.label())));
        assertThat(event.prose()).contains("Languages option “"+(before==null?after.label():before.label())+"”");
    }
    @Test void relationshipProseAndValuesUseHistoricalLabels(){
        var event=new PositionHistoryEvent.ManagerChanged(new Position(POSITION,id(8),null,id(10)),new Position(POSITION,id(9),null,id(10)),Map.of("displayName","Alex Morgan","previousReferenceDisplayName","Maya Chen","currentReferenceDisplayName","Sam Okafor"));
        var result=factory.event(0,event,HistoryReferenceLabels.empty());
        assertThat(result.prose()).isEqualTo("Alex Morgan's manager changed from Maya Chen to Sam Okafor.");
        assertThat(result.changes().getFirst().previous().references().getFirst().id()).isEqualTo(id(8));
        assertThat(result.changes().getFirst().current().references().getFirst().displayName()).isEqualTo("Sam Okafor");
    }
    @Test void summariesUseImmutableActorAndControlRelations(){
        for(var kind:OrganisationChangeKind.values()){
            var source=kind==OrganisationChangeKind.UNDO?OrganisationChangeSource.UNDO:kind==OrganisationChangeKind.REDO?OrganisationChangeSource.REDO:OrganisationChangeSource.ADMINISTRATOR_EDIT;
            var summary=factory.summary(set(kind,source),kind==OrganisationChangeKind.BASELINE?List.of():List.of(new OrganisationHistoryEventCodec().encode(events().findFirst().orElseThrow())),cursor());
            assertThat(summary.actor().displayName()).isEqualTo("Deleted administrator");assertThat(summary.kind()).isEqualTo(kind);assertThat(summary.prose()).contains("Deleted administrator");assertThat(summary.proseVersion()).isEqualTo(1);
            assertThat(summary.undoEligible()).isEqualTo(kind==OrganisationChangeKind.ORDINARY);
            assertThat(summary.targetChangeSetId()).isEqualTo(kind==OrganisationChangeKind.UNDO||kind==OrganisationChangeKind.REDO?id(7):null);
        }
    }
    @Test void importSummaryWhitelistsNumericMetadata(){
        var change=set(OrganisationChangeKind.ORDINARY,OrganisationChangeSource.CSV_USER_IMPORT);
        var imported=new StoredOrganisationChangeSet(change.id(),1,change.committedAt(),PERSON,"Deleted administrator",change.kind(),change.source(),id(20),id(21),id(22),BASE,null,null,Map.of("rowCount","8","createdPeople","4","filename","secret.csv","email","secret@example.com"));
        var summary=factory.summary(imported,List.of(),cursor());
        String json=JsonMapper.builder().build().writeValueAsString(summary);assertThat(json).contains("4 people created").doesNotContain("secret.csv","secret@example.com");assertThat(summary.importSummary().rowCount()).isEqualTo(8);
    }
    static Stream<CustomProfileValue> values(){return Stream.of(new CustomProfileValue.ShortText(FIELD,"Short"),new CustomProfileValue.LongText(FIELD,"Long"),new CustomProfileValue.Decimal(FIELD,"1.25"),new CustomProfileValue.BooleanValue(FIELD,true),new CustomProfileValue.CalendarDate(FIELD,java.time.LocalDate.of(2026,12,3)),new CustomProfileValue.HttpsUrl(FIELD,"https://example.com"),new CustomProfileValue.Email(FIELD,"person@example.com"),new CustomProfileValue.Phone(FIELD,"+44 1234","441234"),new CustomProfileValue.SingleSelect(FIELD,OPTION),new CustomProfileValue.MultiSelect(FIELD,List.of(OPTION)));}
    @ParameterizedTest @MethodSource("values") void allCustomValueTypesHaveExplicitDisplayValues(CustomProfileValue value){
        var event=new ProfileHistoryEvent.CustomValuesChanged(new HistorySubject("person",PERSON,"Alex"),FIELD,null,value,Map.of("field."+FIELD+".label","Languages","option."+OPTION+".label","English"));
        var change=factory.event(0,event,HistoryReferenceLabels.empty()).changes().getFirst();assertThat(change.previous().values()).isEmpty();assertThat(change.previous().references()).isEmpty();assertThat(change.label()).isEqualTo("Languages");assertThat(change.current().values().size()+change.current().references().size()).isEqualTo(1);
        assertThat(factory.event(0,event,HistoryReferenceLabels.empty()).prose()).doesNotContain("441234");
    }
    @Test void linksRetainDisplayOrderAndTypeWithoutDerivedPrivateValues(){
        var before=new StandardProfile(null,null,null,null,null,null,null,null,List.of(),List.of(),List.of(new ProfileLink(id(20),com.jm.simpleorgchart.personprofile.ProfileLinkType.OTHER,"Second","https://second.example",1),new ProfileLink(id(21),com.jm.simpleorgchart.personprofile.ProfileLinkType.OTHER,"First","https://first.example",0)));
        var event=new ProfileHistoryEvent.StandardReplaced(new HistorySubject("person",PERSON,"Alex"),null,before,Map.of());
        var links=factory.event(0,event,HistoryReferenceLabels.empty()).changes().stream().filter(c->c.field().equals("links")).findFirst().orElseThrow();
        assertThat(links.current().references()).extracting(HistoryReferenceResponse::id).containsExactly(id(21),id(20));
        assertThat(links.current().references().getFirst().displayName()).contains("First","https://first.example");
    }
    @Test void restoredFieldValuesResolveLabelsFromTheRestoredHistoricalCatalogue(){
        var setup=new CompletedSetup(PERSON,id(10),null);
        var absent=new OrganisationHistoryState(setup,List.of(),List.of(),List.of(),List.of(),List.of());
        var restored=new OrganisationHistoryState(setup,List.of(),List.of(),List.of(),List.of(),List.of(definition("Archived language",false).withOptions(List.of(new FieldOption(OPTION,"Historical English",0,false)))));
        var event=new ProfileHistoryEvent.CustomValuesChanged(new HistorySubject("person",PERSON,"Deleted Alex"),FIELD,null,new CustomProfileValue.SingleSelect(FIELD,OPTION),Map.of());
        var result=factory.event(0,event,HistoryReferenceLabels.of(absent,restored));
        assertThat(result.changes().getFirst().label()).isEqualTo("Archived language");assertThat(result.changes().getFirst().current().references().getFirst().displayName()).isEqualTo("Historical English");
        assertThat(result.prose()).contains("Deleted Alex","archived language","Historical English");
    }
}

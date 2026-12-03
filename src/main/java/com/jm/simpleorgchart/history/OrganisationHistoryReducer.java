package com.jm.simpleorgchart.history;

import java.util.*;
import java.util.function.Function;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent.PersonShell;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent.DefinitionSnapshot;

/** Exact facet preconditions, with global invariants validated at the atomic change-set boundary. */
public final class OrganisationHistoryReducer {
    public OrganisationHistoryState apply(OrganisationHistoryState state,OrganisationHistoryEvent event) {
        return applyChangeSet(state,List.of(event));
    }
    public OrganisationHistoryState applyChangeSet(OrganisationHistoryState state,Iterable<? extends OrganisationHistoryEvent> events){
        var batch=beginChangeSet(state);for(var event:events)batch.apply(event);return batch.finish();
    }
    public ChangeSet beginChangeSet(OrganisationHistoryState state){return new ChangeSet(Objects.requireNonNull(state));}
    /** A private working projection cannot escape before complete graph validation. */
    public static final class ChangeSet {
        private final CompletedSetup setup;
        private List<Person> people;private List<Position> positions;private List<Team> teams;
        private List<JobRole> roles;private List<FieldDefinition> definitions;
        private boolean closed;
        private ChangeSet(OrganisationHistoryState state){setup=state.setup();people=state.people();positions=state.positions();teams=state.teams();roles=state.jobRoles();definitions=state.fieldDefinitions();}
        public void apply(OrganisationHistoryEvent event){
        if(closed)throw new IllegalStateException("Change set is closed");
        Objects.requireNonNull(event);
        try {
        switch(event) {
            case PersonHistoryEvent.Created e -> people=replace(people,null,e.current().person(),Person::id);
            case PersonHistoryEvent.Deleted e -> people=replace(people,e.previous().person(),null,Person::id);
            case PersonHistoryEvent.DetailsChanged e -> people=structure(people,e.previous(),e.current());
            case PersonHistoryEvent.RolesChanged e -> people=structure(people,e.previous(),e.current());
            case PersonHistoryEvent.PositionChanged e -> people=structure(people,e.previous(),e.current());
            case PersonHistoryEvent.OnboardingChanged e -> {
                var p=person(people,e.subject().id());expect(p.onboardingState(),e.previous());
                people=replace(people,p,new Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),e.current(),p.profile(),p.customValues(),p.hiddenFields(),p.photo()),Person::id);
            }
            case ProfileHistoryEvent.StandardReplaced e -> {
                var p=person(people,e.subject().id());expect(p.profile(),e.previous());people=replace(people,p,facets(p,e.current(),p.customValues(),p.hiddenFields(),p.photo()),Person::id);
            }
            case ProfileHistoryEvent.CustomValuesChanged e -> {
                var p=person(people,e.subject().id());var old=p.customValues().stream().filter(v->v.definitionId().equals(e.definitionId())).findFirst().orElse(null);expect(old,e.previous());
                var values=new ArrayList<>(p.customValues());values.removeIf(v->v.definitionId().equals(e.definitionId()));if(e.current()!=null)values.add(e.current());
                people=replace(people,p,facets(p,p.profile(),values,p.hiddenFields(),p.photo()),Person::id);
            }
            case ProfileHistoryEvent.FieldVisibilityChanged e -> {
                var p=person(people,e.subject().id());var hidden=new HiddenField(e.definitionId());expect(p.hiddenFields().contains(hidden),e.previous());
                var values=new ArrayList<>(p.hiddenFields());values.remove(hidden);if(e.current())values.add(hidden);
                people=replace(people,p,facets(p,p.profile(),p.customValues(),values,p.photo()),Person::id);
            }
            case ProfilePhotoHistoryEvent e -> {
                var p=person(people,e.subject().id());expect(p.photo(),e.previousPhoto()==null?null:e.previousPhoto().digest());
                people=replace(people,p,facets(p,p.profile(),p.customValues(),p.hiddenFields(),e.currentPhoto()==null?null:e.currentPhoto().digest()),Person::id);
            }
            case PositionHistoryEvent e -> positions=replace(positions,e.previous(),e.current(),Position::id);
            case TeamHistoryEvent e -> teams=replace(teams,e.previous(),e.current(),Team::id);
            case JobRoleHistoryEvent e -> roles=replace(roles,e.previous(),e.current(),JobRole::id);
            case ProfileFieldHistoryEvent.DefinitionCreated e -> definitions=replace(definitions,null,e.current().definition(),FieldDefinition::id);
            case ProfileFieldHistoryEvent.DefinitionDeleted e -> definitions=replace(definitions,e.previous().definition(),null,FieldDefinition::id);
            case ProfileFieldHistoryEvent.DefinitionReplaced e -> definitions=metadata(definitions,e.previous(),e.current());
            case ProfileFieldHistoryEvent.DefinitionActivationChanged e -> definitions=metadata(definitions,e.previous(),e.current());
            case ProfileFieldHistoryEvent.OptionCreated e -> definitions=option(definitions,e.subject().id(),null,e.current());
            case ProfileFieldHistoryEvent.OptionDeleted e -> definitions=option(definitions,e.subject().id(),e.previous(),null);
            case ProfileFieldHistoryEvent.OptionReplaced e -> definitions=option(definitions,e.subject().id(),e.previous(),e.current());
            case ProfileFieldHistoryEvent.OptionActivationChanged e -> definitions=option(definitions,e.subject().id(),e.previous(),e.current());
            case ProfileFieldHistoryEvent.OptionsReordered e -> definitions=option(definitions,e.subject().id(),e.previous(),e.current());
            default -> throw new IllegalArgumentException("Unsupported history event: "+event.stableType());
        }
        }catch(RuntimeException exception){closed=true;throw exception;}
        }
        public OrganisationHistoryState finish(){
            if(closed)throw new IllegalStateException("Change set is closed");closed=true;
            return new OrganisationHistoryState(setup,people,positions,teams,roles,definitions);
        }
    }
    private static List<Person> structure(List<Person> people,PersonShell before,PersonShell after){
        var p=person(people,before.id());expect(PersonShell.of(p),before);return replace(people,p,after.merge(p),Person::id);
    }
    private static List<FieldDefinition> metadata(List<FieldDefinition> definitions,DefinitionSnapshot before,DefinitionSnapshot after){
        var d=definition(definitions,before.id());expect(DefinitionSnapshot.of(d),before);return replace(definitions,d,after.withOptions(d.options()),FieldDefinition::id);
    }
    private static List<FieldDefinition> option(List<FieldDefinition> definitions,UUID id,FieldOption before,FieldOption after){
        var d=definition(definitions,id);return replace(definitions,d,DefinitionSnapshot.of(d).withOptions(replace(d.options(),before,after,FieldOption::id)),FieldDefinition::id);
    }
    private static Person person(List<Person> people,UUID id){return people.stream().filter(p->p.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Person does not exist"));}
    private static FieldDefinition definition(List<FieldDefinition> definitions,UUID id){return definitions.stream().filter(d->d.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Definition does not exist"));}
    private static Person facets(Person p,StandardProfile profile,List<com.jm.simpleorgchart.personprofile.CustomProfileValue> values,List<HiddenField> hidden,PhotoDigest photo){return new Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState(),profile,values,hidden,photo);}
    private static void expect(Object actual,Object expected){if(!Objects.equals(actual,expected))throw new IllegalArgumentException("Event previous snapshot does not match state");}
    private static <T>List<T> replace(List<T> values,T previous,T current,Function<T,UUID> id){
        UUID subjectId=id.apply(previous==null?current:previous);T existing=values.stream().filter(value->id.apply(value).equals(subjectId)).findFirst().orElse(null);expect(existing,previous);
        List<T> result=new ArrayList<>(values);if(previous!=null)result.remove(previous);if(current!=null)result.add(current);return result;
    }
}

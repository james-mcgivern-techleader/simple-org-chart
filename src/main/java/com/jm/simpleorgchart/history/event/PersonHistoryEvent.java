package com.jm.simpleorgchart.history.event;

import java.util.*;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.user.*;

/** Structural person transitions never carry unrelated profile data. */
public sealed interface PersonHistoryEvent extends OrganisationHistoryEvent permits PersonHistoryEvent.Created,
        PersonHistoryEvent.DetailsChanged, PersonHistoryEvent.RolesChanged, PersonHistoryEvent.PositionChanged,
        PersonHistoryEvent.OnboardingChanged, PersonHistoryEvent.Deleted {
    record PersonShell(UUID id,String fullName,EmailAddress email,UUID positionId,String supplierName,
            Set<UserRole> roles,UserOnboardingState onboardingState) {
        public PersonShell {
            var valid=new Person(id,fullName,email,positionId,supplierName,roles,onboardingState,null,List.of(),List.of(),null);
            roles=valid.roles();supplierName=valid.supplierName();
        }
        public static PersonShell of(Person p) {return new PersonShell(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState());}
        public Person person() {return new Person(id,fullName,email,positionId,supplierName,roles,onboardingState,null,List.of(),List.of(),null);}
        public Person merge(Person p) {return new Person(id,fullName,email,positionId,supplierName,roles,onboardingState,p.profile(),p.customValues(),p.hiddenFields(),p.photo());}
        public HistorySubject subject() {return new HistorySubject("person",id,fullName);}
    }
    @Override default int schemaVersion(){return 1;}
    record Created(PersonShell current,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public Created {Objects.requireNonNull(current);displayArguments=arguments(displayArguments);}
        public Created(Person current,Map<String,String> arguments){this(shellOnly(current),arguments);}
        public String stableType(){return "person.created";}
        public HistorySubject subject(){return current.subject();}
        public Deleted inverse(){return new Deleted(current,displayArguments);}
    }
    record Deleted(PersonShell previous,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public Deleted {Objects.requireNonNull(previous);displayArguments=arguments(displayArguments);}
        public Deleted(Person previous,Map<String,String> arguments){this(shellOnly(previous),arguments);}
        public String stableType(){return "person.deleted";}
        public HistorySubject subject(){return previous.subject();}
        public Created inverse(){return new Created(previous,displayArguments);}
    }
    record DetailsChanged(PersonShell previous,PersonShell current,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public DetailsChanged {
            var expected=new PersonShell(previous.id(),current.fullName(),current.email(),previous.positionId(),current.supplierName(),previous.roles(),previous.onboardingState());
            if(!expected.equals(current))throw new IllegalArgumentException("Change includes unrelated person fields");
            displayArguments=arguments(displayArguments);
        }
        public DetailsChanged(Person previous,Person current,Map<String,String> arguments){this(PersonShell.of(previous),structuralCurrent(previous,current),arguments);}
        public String stableType(){return "person.details-changed";}
        public HistorySubject subject(){return current.subject();}
        public DetailsChanged inverse(){return new DetailsChanged(current,previous,displayArguments);}
    }
    record RolesChanged(PersonShell previous,PersonShell current,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public RolesChanged {
            var expected=new PersonShell(previous.id(),previous.fullName(),previous.email(),previous.positionId(),previous.supplierName(),current.roles(),previous.onboardingState());
            if(!expected.equals(current))throw new IllegalArgumentException("Change includes unrelated person fields");
            displayArguments=arguments(displayArguments);
        }
        public RolesChanged(Person previous,Person current,Map<String,String> arguments){this(PersonShell.of(previous),structuralCurrent(previous,current),arguments);}
        public String stableType(){return "person.roles-changed";}
        public HistorySubject subject(){return current.subject();}
        public RolesChanged inverse(){return new RolesChanged(current,previous,displayArguments);}
    }
    record PositionChanged(PersonShell previous,PersonShell current,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public PositionChanged {
            var expected=new PersonShell(previous.id(),previous.fullName(),previous.email(),current.positionId(),previous.supplierName(),previous.roles(),previous.onboardingState());
            if(!expected.equals(current))throw new IllegalArgumentException("Change includes unrelated person fields");
            displayArguments=arguments(displayArguments);
        }
        public PositionChanged(Person previous,Person current,Map<String,String> arguments){this(PersonShell.of(previous),structuralCurrent(previous,current),arguments);}
        public String stableType(){return "person.position-changed";}
        public HistorySubject subject(){return current.subject();}
        public PositionChanged inverse(){
            Map<String,String> labels=new TreeMap<>(displayArguments);String old=labels.remove("previousReferenceDisplayName"),next=labels.remove("currentReferenceDisplayName");
            if(next!=null)labels.put("previousReferenceDisplayName",next);if(old!=null)labels.put("currentReferenceDisplayName",old);
            return new PositionChanged(current,previous,labels);
        }
    }
    record OnboardingChanged(HistorySubject subject,UserOnboardingState previous,UserOnboardingState current,Map<String,String> displayArguments) implements PersonHistoryEvent {
        public OnboardingChanged {
            requirePerson(subject);Objects.requireNonNull(previous);Objects.requireNonNull(current);
            if(previous==current)throw new IllegalArgumentException("Onboarding must change");displayArguments=arguments(displayArguments);
        }
        public OnboardingChanged(Person previous,Person current,Map<String,String> arguments){this(onboardingSubject(previous,current),previous.onboardingState(),current.onboardingState(),arguments);}
        public String stableType(){return "person.onboarding-changed";}
        public OnboardingChanged inverse(){return new OnboardingChanged(subject,current,previous,displayArguments);}
    }
    static HistorySubject subject(Person p){return PersonShell.of(p).subject();}
    static void requirePerson(HistorySubject subject){Objects.requireNonNull(subject);if(!subject.type().equals("person"))throw new IllegalArgumentException("Person subject is required");}
    private static PersonShell shellOnly(Person p){var shell=PersonShell.of(p);if(!shell.person().equals(p))throw new IllegalArgumentException("Person facets require separate events");return shell;}
    private static PersonShell structuralCurrent(Person before,Person after){
        if(!Objects.equals(before.profile(),after.profile())||!before.customValues().equals(after.customValues())||!before.hiddenFields().equals(after.hiddenFields())||!Objects.equals(before.photo(),after.photo()))throw new IllegalArgumentException("Change includes unrelated profile fields");
        return PersonShell.of(after);
    }
    private static HistorySubject onboardingSubject(Person before,Person after){
        var expected=new Person(before.id(),before.fullName(),before.email(),before.positionId(),before.supplierName(),before.roles(),after.onboardingState(),before.profile(),before.customValues(),before.hiddenFields(),before.photo());
        if(!expected.equals(after))throw new IllegalArgumentException("Onboarding must be the only change");return subject(after);
    }
    private static Map<String,String> arguments(Map<String,String> values){return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values)));}
}

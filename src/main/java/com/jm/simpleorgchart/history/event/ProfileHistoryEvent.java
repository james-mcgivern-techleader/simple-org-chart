package com.jm.simpleorgchart.history.event;

import java.util.*;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;

/** One bounded person-owned facet per event; archived facets never accumulate in a payload. */
public sealed interface ProfileHistoryEvent extends OrganisationHistoryEvent permits ProfileHistoryEvent.StandardReplaced,
        ProfileHistoryEvent.CustomValuesChanged,ProfileHistoryEvent.FieldVisibilityChanged {
    @Override default int schemaVersion(){return 1;}
    record StandardReplaced(HistorySubject subject,StandardProfile previous,StandardProfile current,Map<String,String> displayArguments) implements ProfileHistoryEvent {
        public StandardReplaced {PersonHistoryEvent.requirePerson(subject);changed(previous,current);displayArguments=arguments(displayArguments);}
        public StandardReplaced(Person previous,Person current,Map<String,String> arguments){this(validSubject(previous,current,Change.STANDARD),previous.profile(),current.profile(),arguments);}
        public String stableType(){return "profile.standard-replaced";}
        public StandardReplaced inverse(){return new StandardReplaced(subject,current,previous,displayArguments);}
    }
    record CustomValuesChanged(HistorySubject subject,UUID definitionId,CustomProfileValue previous,CustomProfileValue current,Map<String,String> displayArguments) implements ProfileHistoryEvent {
        public CustomValuesChanged {
            PersonHistoryEvent.requirePerson(subject);Objects.requireNonNull(definitionId);changed(previous,current);
            if(previous!=null&&!previous.definitionId().equals(definitionId)||current!=null&&!current.definitionId().equals(definitionId))throw new IllegalArgumentException("Custom value identity must not change");
            displayArguments=arguments(displayArguments);
        }
        public CustomValuesChanged(Person previous,Person current,Map<String,String> arguments){
            this(validSubject(previous,current,Change.CUSTOM),changedDefinition(previous,current),value(previous,changedDefinition(previous,current)),value(current,changedDefinition(previous,current)),arguments);
        }
        public String stableType(){return "profile.custom-values-changed";}
        public CustomValuesChanged inverse(){return new CustomValuesChanged(subject,definitionId,current,previous,displayArguments);}
    }
    record FieldVisibilityChanged(HistorySubject subject,UUID definitionId,boolean previous,boolean current,Map<String,String> displayArguments) implements ProfileHistoryEvent {
        public FieldVisibilityChanged {PersonHistoryEvent.requirePerson(subject);Objects.requireNonNull(definitionId);changed(previous,current);displayArguments=arguments(displayArguments);}
        public FieldVisibilityChanged(Person previous,Person current,Map<String,String> arguments){this(validSubject(previous,current,Change.VISIBILITY),changedVisibility(previous,current),previous.hiddenFields().contains(new HiddenField(changedVisibility(previous,current))),current.hiddenFields().contains(new HiddenField(changedVisibility(previous,current))),arguments);}
        public String stableType(){return "profile.field-visibility-changed";}
        public FieldVisibilityChanged inverse(){return new FieldVisibilityChanged(subject,definitionId,current,previous,displayArguments);}
    }
    enum Change {STANDARD,CUSTOM,VISIBILITY}
    private static HistorySubject validSubject(Person before,Person after,Change change){
        var expected=new Person(before.id(),before.fullName(),before.email(),before.positionId(),before.supplierName(),before.roles(),before.onboardingState(),
                change==Change.STANDARD?after.profile():before.profile(),change==Change.CUSTOM?after.customValues():before.customValues(),change==Change.VISIBILITY?after.hiddenFields():before.hiddenFields(),before.photo());
        if(!expected.equals(after))throw new IllegalArgumentException("Change includes unrelated person fields");return PersonHistoryEvent.subject(after);
    }
    private static UUID changedDefinition(Person before,Person after){
        Set<UUID> ids=new TreeSet<>();before.customValues().forEach(v->ids.add(v.definitionId()));after.customValues().forEach(v->ids.add(v.definitionId()));
        var changed=ids.stream().filter(id->!Objects.equals(value(before,id),value(after,id))).toList();
        if(changed.size()!=1)throw new IllegalArgumentException("Exactly one custom value must change");return changed.getFirst();
    }
    private static CustomProfileValue value(Person p,UUID id){return p.customValues().stream().filter(v->v.definitionId().equals(id)).findFirst().orElse(null);}
    private static UUID changedVisibility(Person before,Person after){
        Set<HiddenField> changed=new HashSet<>(before.hiddenFields());for(var hidden:after.hiddenFields())if(!changed.add(hidden))changed.remove(hidden);
        if(changed.size()!=1)throw new IllegalArgumentException("Exactly one visibility must change");return changed.iterator().next().definitionId();
    }
    private static void changed(Object before,Object after){if(Objects.equals(before,after))throw new IllegalArgumentException("Facet must change");}
    private static Map<String,String> arguments(Map<String,String> values){return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values)));}
}

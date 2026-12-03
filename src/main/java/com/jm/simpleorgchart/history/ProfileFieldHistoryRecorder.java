package com.jm.simpleorgchart.history;

import java.util.*;
import org.springframework.stereotype.Component;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.user.UserRepository;

/** Catalogue metadata, options and dependent person facets are independently bounded and ordered. */
@Component
public class ProfileFieldHistoryRecorder {
    private final ProfileFieldOptionRepository options;
    private final PersonCustomFieldValueRepository values;
    private final PersonFieldVisibilityRepository visibility;
    private final UserRepository users;
    public ProfileFieldHistoryRecorder(ProfileFieldOptionRepository options,PersonCustomFieldValueRepository values,PersonFieldVisibilityRepository visibility,UserRepository users){this.options=options;this.values=values;this.visibility=visibility;this.users=users;}
    public record PersonFieldState(HistorySubject subject,CustomProfileValue value,boolean hidden){}
    public record Snapshot(FieldDefinition definition,List<PersonFieldState> people){}
    public Snapshot read(ProfileFieldDefinition d){
        var field=new FieldDefinition(d.getId(),d.getStableKey(),d.getOrigin(),d.getSystemFieldShape(),d.getCustomFieldType(),d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),d.isActive(),d.isUserHideable(),d.isKeyLocked(),d.isTypeLocked(),d.isHideabilityLocked(),d.isDeletionLocked(),options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(d.getId()).stream().map(o->new FieldOption(o.getId(),o.getLabel(),o.getDisplayOrder(),o.isActive())).toList());
        Map<UUID,CustomProfileValue> custom=new TreeMap<>();for(var value:values.findAllByDefinitionId(d.getId()))custom.put(value.getPersonId(),value.toValue());
        Set<UUID> hidden=new TreeSet<>();for(var row:visibility.findAllByFieldDefinitionId(d.getId()))hidden.add(row.getPersonId());
        Set<UUID> ids=new TreeSet<>(custom.keySet());ids.addAll(hidden);Map<UUID,String> names=new HashMap<>();users.findAllById(ids).forEach(u->names.put(u.getId(),u.getFullName()));
        return new Snapshot(field,ids.stream().map(id->new PersonFieldState(new HistorySubject("person",id,names.get(id)),custom.get(id),hidden.contains(id))).toList());
    }
    public void created(OrganisationWrite write,ProfileFieldDefinition d){
        var field=read(d).definition();write.record(new DefinitionCreated(DefinitionSnapshot.of(field),Map.of()));
        for(var option:field.options())write.record(new OptionCreated(ProfileFieldHistoryEvent.subject(field),option,Map.of()));
    }
    public void deleted(OrganisationWrite write,Snapshot before){
        for(var p:before.people())removeDependencies(write,before.definition(),p,new PersonFieldState(p.subject(),null,false));
        for(var option:before.definition().options())write.record(new OptionDeleted(ProfileFieldHistoryEvent.subject(before.definition()),option,Map.of()));
        write.record(new DefinitionDeleted(DefinitionSnapshot.of(before.definition()),Map.of()));
    }
    public void replaced(OrganisationWrite write,Snapshot before,ProfileFieldDefinition d){
        var after=read(d);var old=before.definition();var target=after.definition();
        Map<UUID,PersonFieldState> oldPeople=index(before.people()),newPeople=index(after.people());Set<UUID> ids=new TreeSet<>(oldPeople.keySet());ids.addAll(newPeople.keySet());
        for(UUID id:ids){var previous=oldPeople.get(id);var current=newPeople.get(id);if(previous!=null)removeDependencies(write,old,previous,current==null?new PersonFieldState(previous.subject(),null,false):current);}
        var oldMetadata=DefinitionSnapshot.of(old);var newMetadata=DefinitionSnapshot.of(target);
        if(!oldMetadata.equals(newMetadata)){
            var activeOnly=new FieldDefinition(old.id(),old.stableKey(),old.origin(),old.systemFieldShape(),old.customFieldType(),old.label(),old.helpText(),old.displaySection(),old.displayOrder(),target.active(),old.userHideable(),old.keyLocked(),old.typeLocked(),old.hideabilityLocked(),old.deletionLocked(),List.of());
            write.record(DefinitionSnapshot.of(activeOnly).equals(newMetadata)?new DefinitionActivationChanged(oldMetadata,newMetadata,Map.of()):new DefinitionReplaced(oldMetadata,newMetadata,Map.of()));
        }
        Map<UUID,FieldOption> oldOptions=optionIndex(old.options()),newOptions=optionIndex(target.options());var subject=ProfileFieldHistoryEvent.subject(target);
        for(var option:old.options())if(!newOptions.containsKey(option.id()))write.record(new OptionDeleted(subject,option,Map.of()));
        for(var option:target.options()){
            var previous=oldOptions.get(option.id());if(previous==null){write.record(new OptionCreated(subject,option,Map.of()));continue;}
            var content=new FieldOption(option.id(),option.label(),previous.displayOrder(),option.active());
            if(!previous.equals(content))write.record(previous.label().equals(content.label())?new OptionActivationChanged(subject,previous,content,Map.of()):new OptionReplaced(subject,previous,content,Map.of()));
            if(!content.equals(option))write.record(new OptionsReordered(subject,content,option,Map.of()));
        }
        for(UUID id:ids){var previous=oldPeople.get(id);var current=newPeople.get(id);if(current!=null)addDependencies(write,target,previous==null?new PersonFieldState(current.subject(),null,false):previous,current);}
    }
    private static void removeDependencies(OrganisationWrite write,FieldDefinition field,PersonFieldState before,PersonFieldState after){
        var labels=Map.of("field."+field.id()+".label",field.label());
        if(before.hidden()&&(!after.hidden()||!Objects.equals(before.value(),after.value())))write.record(new ProfileHistoryEvent.FieldVisibilityChanged(before.subject(),field.id(),true,false,labels));
        if(before.value()!=null&&!Objects.equals(before.value(),after.value()))write.record(new ProfileHistoryEvent.CustomValuesChanged(before.subject(),field.id(),before.value(),null,labels));
    }
    private static void addDependencies(OrganisationWrite write,FieldDefinition field,PersonFieldState before,PersonFieldState after){
        var labels=Map.of("field."+field.id()+".label",field.label());
        if(after.value()!=null&&!Objects.equals(before.value(),after.value()))write.record(new ProfileHistoryEvent.CustomValuesChanged(after.subject(),field.id(),null,after.value(),labels));
        if(after.hidden()&&(!before.hidden()||!Objects.equals(before.value(),after.value())))write.record(new ProfileHistoryEvent.FieldVisibilityChanged(after.subject(),field.id(),false,true,labels));
    }
    private static Map<UUID,PersonFieldState> index(List<PersonFieldState> people){Map<UUID,PersonFieldState> result=new HashMap<>();people.forEach(p->result.put(p.subject().id(),p));return result;}
    private static Map<UUID,FieldOption> optionIndex(List<FieldOption> options){Map<UUID,FieldOption> result=new HashMap<>();options.forEach(o->result.put(o.id(),o));return result;}
}

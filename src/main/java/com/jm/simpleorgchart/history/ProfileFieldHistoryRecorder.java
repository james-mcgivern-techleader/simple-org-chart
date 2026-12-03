package com.jm.simpleorgchart.history;

import java.util.*;
import org.springframework.stereotype.Component;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.setup.OrganisationWrite;

/** Captures catalogue commands and their dependent value/privacy projections in stable order. */
@Component
public class ProfileFieldHistoryRecorder {
    private final ProfileFieldOptionRepository options;
    private final PersonCustomFieldValueRepository values;
    private final PersonFieldVisibilityRepository visibility;
    public ProfileFieldHistoryRecorder(ProfileFieldOptionRepository options,PersonCustomFieldValueRepository values,PersonFieldVisibilityRepository visibility) {
        this.options=options;this.values=values;this.visibility=visibility;
    }
    public record Snapshot(FieldDefinition definition,List<PersonFieldState> people) {}
    public Snapshot read(ProfileFieldDefinition d) {
        var field=new FieldDefinition(d.getId(),d.getStableKey(),d.getOrigin(),d.getSystemFieldShape(),d.getCustomFieldType(),d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),d.isActive(),d.isUserHideable(),d.isKeyLocked(),d.isTypeLocked(),d.isHideabilityLocked(),d.isDeletionLocked(),options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(d.getId()).stream().map(o->new FieldOption(o.getId(),o.getLabel(),o.getDisplayOrder(),o.isActive())).toList());
        return new Snapshot(field,people());
    }
    public List<PersonFieldState> people() {
        Map<UUID,List<CustomProfileValue>> custom=new TreeMap<>();Map<UUID,List<HiddenField>> hidden=new TreeMap<>();
        for(var value:values.findAll())custom.computeIfAbsent(value.getPersonId(),id->new ArrayList<>()).add(value.toValue());
        for(var value:visibility.findAll())hidden.computeIfAbsent(value.getPersonId(),id->new ArrayList<>()).add(new HiddenField(value.getFieldDefinitionId()));
        Set<UUID> ids=new TreeSet<>(custom.keySet());ids.addAll(hidden.keySet());
        return ids.stream().map(id->new PersonFieldState(id,custom.getOrDefault(id,List.of()),hidden.getOrDefault(id,List.of()))).toList();
    }
    public void created(OrganisationWrite write,ProfileFieldDefinition d) {write.record(new DefinitionCreated(read(d).definition(),List.of(),List.of(),Map.of()));}
    public void deleted(OrganisationWrite write,Snapshot before) {write.record(new DefinitionDeleted(before.definition(),List.of(),List.of(),Map.of()));}
    public void replaced(OrganisationWrite write,Snapshot before,ProfileFieldDefinition d) {
        Snapshot after=read(d);FieldDefinition current=before.definition(),target=after.definition();
        List<ProfileFieldHistoryEvent> events=new ArrayList<>();
        FieldDefinition metadata=withOptions(target,current.options());
        if(!current.equals(metadata)) {
            FieldDefinition activation=withActive(current,metadata.active());
            events.add(activation.equals(metadata)?new DefinitionActivationChanged(current,metadata,List.of(),List.of(),Map.of()):new DefinitionReplaced(current,metadata,List.of(),List.of(),Map.of()));
            current=metadata;
        }
        Set<UUID> targetIds=new HashSet<>();target.options().forEach(o->targetIds.add(o.id()));
        for(var old:List.copyOf(current.options()))if(!targetIds.contains(old.id())) {
            var next=withOptions(current,current.options().stream().filter(o->!o.id().equals(old.id())).toList());
            events.add(new OptionDeleted(current,next,List.of(),List.of(),Map.of()));current=next;
        }
        for(var option:target.options()) {
            var old=current.options().stream().filter(o->o.id().equals(option.id())).findFirst().orElse(null);
            var nextOptions=new ArrayList<>(current.options());
            if(old==null) {
                nextOptions.add(option);var next=withOptions(current,nextOptions);events.add(new OptionCreated(current,next,List.of(),List.of(),Map.of()));current=next;
            } else if(!old.label().equals(option.label()) || old.active()!=option.active()) {
                nextOptions.remove(old);nextOptions.add(new FieldOption(old.id(),option.label(),old.displayOrder(),option.active()));var next=withOptions(current,nextOptions);
                events.add(old.label().equals(option.label())?new OptionActivationChanged(current,next,List.of(),List.of(),Map.of()):new OptionReplaced(current,next,List.of(),List.of(),Map.of()));current=next;
            }
        }
        if(!current.equals(target))events.add(new OptionsReordered(current,target,List.of(),List.of(),Map.of()));
        var previousPeople=new ArrayList<PersonFieldState>();var currentPeople=new ArrayList<PersonFieldState>();
        Map<UUID,PersonFieldState> oldPeople=index(before.people()),newPeople=index(after.people());Set<UUID> ids=new TreeSet<>(oldPeople.keySet());ids.addAll(newPeople.keySet());
        for(UUID id:ids) {
            var old=oldPeople.getOrDefault(id,new PersonFieldState(id,List.of(),List.of()));var next=newPeople.getOrDefault(id,new PersonFieldState(id,List.of(),List.of()));
            if(!old.equals(next)){previousPeople.add(old);currentPeople.add(next);}
        }
        if(events.isEmpty()) {
            if(!previousPeople.isEmpty())throw new IllegalStateException("Dependent profile state changed without catalogue change");return;
        }
        for(int i=0;i<events.size();i++)write.record(i==events.size()-1?withPeople(events.get(i),previousPeople,currentPeople):events.get(i));
    }
    private static Map<UUID,PersonFieldState> index(List<PersonFieldState> people) {Map<UUID,PersonFieldState> result=new HashMap<>();people.forEach(p->result.put(p.personId(),p));return result;}
    private static FieldDefinition withOptions(FieldDefinition d,List<FieldOption> options) {return new FieldDefinition(d.id(),d.stableKey(),d.origin(),d.systemFieldShape(),d.customFieldType(),d.label(),d.helpText(),d.displaySection(),d.displayOrder(),d.active(),d.userHideable(),d.keyLocked(),d.typeLocked(),d.hideabilityLocked(),d.deletionLocked(),options);}
    private static FieldDefinition withActive(FieldDefinition d,boolean active) {return new FieldDefinition(d.id(),d.stableKey(),d.origin(),d.systemFieldShape(),d.customFieldType(),d.label(),d.helpText(),d.displaySection(),d.displayOrder(),active,d.userHideable(),d.keyLocked(),d.typeLocked(),d.hideabilityLocked(),d.deletionLocked(),d.options());}
    private static ProfileFieldHistoryEvent withPeople(ProfileFieldHistoryEvent e,List<PersonFieldState> before,List<PersonFieldState> after) {
        return switch(e) {
            case DefinitionReplaced v -> new DefinitionReplaced(v.previous(),v.current(),before,after,v.displayArguments());
            case DefinitionActivationChanged v -> new DefinitionActivationChanged(v.previous(),v.current(),before,after,v.displayArguments());
            case OptionCreated v -> new OptionCreated(v.previous(),v.current(),before,after,v.displayArguments());
            case OptionDeleted v -> new OptionDeleted(v.previous(),v.current(),before,after,v.displayArguments());
            case OptionReplaced v -> new OptionReplaced(v.previous(),v.current(),before,after,v.displayArguments());
            case OptionActivationChanged v -> new OptionActivationChanged(v.previous(),v.current(),before,after,v.displayArguments());
            case OptionsReordered v -> new OptionsReordered(v.previous(),v.current(),before,after,v.displayArguments());
            default -> throw new IllegalArgumentException("Unsupported definition replacement event");
        };
    }
}

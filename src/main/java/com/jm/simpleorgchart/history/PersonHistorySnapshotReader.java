package com.jm.simpleorgchart.history;

import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.event.ProfileHistoryEvent;
import com.jm.simpleorgchart.personprofile.PersonPhotoRepository;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;

@Component
@Transactional(readOnly=true)
public class PersonHistorySnapshotReader {
    private final OrganisationHistoryStateReader states;
    private final UserRepository users;
    private final PersonPhotoRepository photos;
    private final OrganisationHistoryBlobStore blobs;
    private final ProfileFieldDefinitionRepository definitions;
    private final ProfileFieldOptionRepository options;
    public PersonHistorySnapshotReader(OrganisationHistoryStateReader states,UserRepository users,PersonPhotoRepository photos,OrganisationHistoryBlobStore blobs,ProfileFieldDefinitionRepository definitions,ProfileFieldOptionRepository options) {
        this.states=states;this.users=users;this.photos=photos;this.blobs=blobs;this.definitions=definitions;this.options=options;
    }
    public Person read(UUID id) {return states.readPerson(users.findById(id).orElseThrow(()->new UserNotFoundException(id)));}
    public Person read(User user) {return states.readPerson(user);}
    @Transactional public Person retainForDeletion(User user) {
        Person snapshot=read(user);photos.findById(user.getId()).ifPresent(photo->blobs.put(photo.getDigest(),photo.getBytes()));return snapshot;
    }
    /** Split independent profile facets into consecutive exact snapshots. */
    public Map<String,String> displayArguments(Person before,Person after) {
        Set<UUID> fieldIds=new TreeSet<>(),optionIds=new TreeSet<>();
        for(var hidden:before.hiddenFields())if(!after.hiddenFields().contains(hidden))fieldIds.add(hidden.definitionId());
        for(var hidden:after.hiddenFields())if(!before.hiddenFields().contains(hidden))fieldIds.add(hidden.definitionId());
        for(var value:before.customValues())if(!after.customValues().contains(value))addReferences(value,fieldIds,optionIds);
        for(var value:after.customValues())if(!before.customValues().contains(value))addReferences(value,fieldIds,optionIds);
        Map<String,String> labels=new TreeMap<>();
        for(UUID id:fieldIds)labels.put("field."+id+".label",definitions.findById(id).orElseThrow().getLabel());
        for(UUID id:optionIds)labels.put("option."+id+".label",options.findById(id).orElseThrow().getLabel());
        return Map.copyOf(labels);
    }
    private static void addReferences(CustomProfileValue value,Set<UUID> fields,Set<UUID> options) {
        fields.add(value.definitionId());
        if(value instanceof CustomProfileValue.SingleSelect single)options.add(single.optionId());
        if(value instanceof CustomProfileValue.MultiSelect multi)options.addAll(multi.optionIds());
    }
    private static Map<String,String> valueArguments(CustomProfileValue before,CustomProfileValue after,Map<String,String> labels) {
        Set<UUID> fields=new HashSet<>(),options=new HashSet<>();
        if(before!=null)addReferences(before,fields,options);if(after!=null)addReferences(after,fields,options);
        Map<String,String> selected=new TreeMap<>();
        for(UUID id:fields) {String key="field."+id+".label";if(labels.containsKey(key))selected.put(key,labels.get(key));}
        for(UUID id:options) {String key="option."+id+".label";if(labels.containsKey(key))selected.put(key,labels.get(key));}
        return Map.copyOf(selected);
    }
    private static Map<String,String> visibilityArguments(Map<String,String> labels) {
        Map<String,String> selected=new TreeMap<>();labels.forEach((key,value)->{if(key.startsWith("field."))selected.put(key,value);});return Map.copyOf(selected);
    }
    public static void recordProfile(OrganisationWrite write,Person before,Person after,Map<String,String> arguments) {
        Person current=before;
        // Remove privacy dependencies before removing values; inverse restores values before privacy.
        var retainedHidden=current.hiddenFields().stream().filter(after.hiddenFields()::contains).toList();
        if(!retainedHidden.equals(current.hiddenFields())) {
            Person next=new Person(current.id(),current.fullName(),current.email(),current.positionId(),current.supplierName(),current.roles(),current.onboardingState(),current.profile(),current.customValues(),retainedHidden,current.photo());
            write.record(new ProfileHistoryEvent.FieldVisibilityChanged(current,next,visibilityArguments(arguments)));current=next;
        }
        if(!Objects.equals(current.profile(),after.profile())) {
            Person next=new Person(current.id(),current.fullName(),current.email(),current.positionId(),current.supplierName(),current.roles(),current.onboardingState(),after.profile(),current.customValues(),current.hiddenFields(),current.photo());
            write.record(new ProfileHistoryEvent.StandardReplaced(current,next,Map.of()));current=next;
        }
        Set<UUID> changedFields=new TreeSet<>();before.customValues().forEach(v->changedFields.add(v.definitionId()));after.customValues().forEach(v->changedFields.add(v.definitionId()));
        for(UUID id:changedFields) {
            var old=current.customValues().stream().filter(v->v.definitionId().equals(id)).findFirst().orElse(null);
            var target=after.customValues().stream().filter(v->v.definitionId().equals(id)).findFirst().orElse(null);
            if(Objects.equals(old,target))continue;
            var values=new ArrayList<>(current.customValues());values.removeIf(v->v.definitionId().equals(id));if(target!=null)values.add(target);
            Person next=new Person(current.id(),current.fullName(),current.email(),current.positionId(),current.supplierName(),current.roles(),current.onboardingState(),current.profile(),values,current.hiddenFields(),current.photo());
            write.record(new ProfileHistoryEvent.CustomValuesChanged(current,next,valueArguments(old,target,arguments)));current=next;
        }
        if(!current.hiddenFields().equals(after.hiddenFields())) {
            Person next=new Person(current.id(),current.fullName(),current.email(),current.positionId(),current.supplierName(),current.roles(),current.onboardingState(),current.profile(),current.customValues(),after.hiddenFields(),current.photo());
            write.record(new ProfileHistoryEvent.FieldVisibilityChanged(current,next,visibilityArguments(arguments)));current=next;
        }
        if(!current.equals(after))throw new IllegalArgumentException("Profile transition includes unrelated person changes");
    }
}

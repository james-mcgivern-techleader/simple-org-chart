package com.jm.simpleorgchart.history;

import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.event.*;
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
    public static void recordProfile(OrganisationWrite write,Person before,Person after,Map<String,String> arguments) {
        profileEvents(before,after,arguments).forEach(write::record);
    }
    /** Pure ordered facet decomposition, also used when constructing full person lifecycle changes. */
    public static List<OrganisationHistoryEvent> profileEvents(Person before,Person after,Map<String,String> arguments) {
        if(!PersonHistoryEvent.PersonShell.of(before).equals(PersonHistoryEvent.PersonShell.of(after))||!Objects.equals(before.photo(),after.photo()))throw new IllegalArgumentException("Profile transition includes unrelated person changes");
        var events=new ArrayList<OrganisationHistoryEvent>();var subject=PersonHistoryEvent.subject(after);
        for(var hidden:before.hiddenFields())if(!after.hiddenFields().contains(hidden))events.add(visibility(subject,hidden.definitionId(),true,false,arguments));
        if(!Objects.equals(before.profile(),after.profile()))events.add(new ProfileHistoryEvent.StandardReplaced(subject,before.profile(),after.profile(),Map.of()));
        Set<UUID> ids=new TreeSet<>();before.customValues().forEach(v->ids.add(v.definitionId()));after.customValues().forEach(v->ids.add(v.definitionId()));
        for(UUID id:ids) {
            var old=before.customValues().stream().filter(v->v.definitionId().equals(id)).findFirst().orElse(null);
            var target=after.customValues().stream().filter(v->v.definitionId().equals(id)).findFirst().orElse(null);
            if(!Objects.equals(old,target))events.add(new ProfileHistoryEvent.CustomValuesChanged(subject,id,old,target,valueArguments(old,target,arguments)));
        }
        for(var hidden:after.hiddenFields())if(!before.hiddenFields().contains(hidden))events.add(visibility(subject,hidden.definitionId(),false,true,arguments));
        return List.copyOf(events);
    }
    private static ProfileHistoryEvent.FieldVisibilityChanged visibility(HistorySubject subject,UUID id,boolean before,boolean after,Map<String,String> arguments) {
        String key="field."+id+".label";return new ProfileHistoryEvent.FieldVisibilityChanged(subject,id,before,after,arguments.containsKey(key)?Map.of(key,arguments.get(key)):Map.of());
    }
    public static List<OrganisationHistoryEvent> creationEvents(Person person,ProfilePhotoHistoryEvent.PhotoReference photo,Map<String,String> arguments) {
        if(!Objects.equals(person.photo(),photo==null?null:photo.digest()))throw new IllegalArgumentException("Retained photo reference does not match person");
        var shell=PersonHistoryEvent.PersonShell.of(person);var subject=shell.subject();var result=new ArrayList<OrganisationHistoryEvent>();
        result.add(new PersonHistoryEvent.Created(shell,Map.of()));
        if(person.profile()!=null)result.add(new ProfileHistoryEvent.StandardReplaced(subject,null,person.profile(),Map.of()));
        for(var value:person.customValues())result.add(new ProfileHistoryEvent.CustomValuesChanged(subject,value.definitionId(),null,value,valueArguments(null,value,arguments)));
        if(photo!=null)result.add(new ProfilePhotoHistoryEvent.Added(subject,photo,Map.of()));
        for(var hidden:person.hiddenFields())result.add(visibility(subject,hidden.definitionId(),false,true,arguments));
        return List.copyOf(result);
    }
    public static List<OrganisationHistoryEvent> deletionEvents(Person person,ProfilePhotoHistoryEvent.PhotoReference photo,Map<String,String> arguments) {
        return creationEvents(person,photo,arguments).reversed().stream().map(OrganisationHistoryEvent::inverse).toList();
    }
    public void recordDeletion(OrganisationWrite write,Person person) {
        var photo=person.photo()==null?null:new ProfilePhotoHistoryEvent.PhotoReference(person.photo(),blobs.require(person.photo().sha256()).length);
        deletionEvents(person,photo,Map.of()).forEach(write::record);
    }
}

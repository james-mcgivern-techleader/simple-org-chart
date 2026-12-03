package com.jm.simpleorgchart.history;

import java.util.*;
import java.util.function.Function;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import com.jm.simpleorgchart.user.UserRole;

/** Applies one validated semantic batch; persistence versions are never replayed from events. */
@Service
@Transactional(propagation=Propagation.MANDATORY)
public class OrganisationHistoryLiveApplier {
    private final OrganisationHistoryLiveRepository repository;
    private final OrganisationHistoryStateReader reader;
    private final OrganisationHistoryBlobStore blobs;
    private final DirectorySearchRefreshService search;
    private final EntityManager entities;
    public OrganisationHistoryLiveApplier(OrganisationHistoryLiveRepository repository,OrganisationHistoryStateReader reader,
            OrganisationHistoryBlobStore blobs,DirectorySearchRefreshService search,EntityManager entities){
        this.repository=repository;this.reader=reader;this.blobs=blobs;this.search=search;this.entities=entities;
    }
    public OrganisationHistoryState apply(OrganisationHistoryState before,List<OrganisationHistoryEvent> events,UUID actorId){
        final OrganisationHistoryState after;
        try {after=new OrganisationHistoryReducer().applyChangeSet(before,events);}
        catch(IllegalArgumentException exception){throw new HistoryControlConflictException();}
        var actor=after.people().stream().filter(p->p.id().equals(actorId)).findFirst();
        if(actor.isEmpty()||!actor.get().roles().contains(UserRole.ADMIN)||after.people().stream().noneMatch(p->p.roles().contains(UserRole.ADMIN)))throw new HistoryControlConflictException();
        if(after.fieldDefinitions().stream().filter(d->d.origin()==com.jm.simpleorgchart.profilefield.ProfileFieldOrigin.CUSTOM&&d.active()).count()>100
                ||after.fieldDefinitions().stream().anyMatch(d->d.options().stream().filter(OrganisationHistoryState.FieldOption::active).count()>100))throw new HistoryControlConflictException();
        // Verify all required bytes before the first live write, including both sides of each photo transition.
        var retained=new HashMap<String,byte[]>();
        for(var event:events)if(event instanceof ProfilePhotoHistoryEvent photo){
            for(var ref:java.util.stream.Stream.of(photo.previousPhoto(),photo.currentPhoto()).filter(Objects::nonNull).toList()){
                byte[] bytes=retained.computeIfAbsent(ref.digest().sha256(),this::requireBlob);
                if(bytes.length!=ref.processedByteSize())throw new IllegalStateException("Retained photo size disagrees with history");
            }
        }
        for(var p:after.people())if(p.photo()!=null)retained.computeIfAbsent(p.photo().sha256(),this::requireBlob);
        entities.flush();repository.lockChanged(before,after);entities.clear();
        if(!reader.readCurrent().equals(before))throw new HistoryControlConflictException();
        repository.apply(before,after,retained);
        entities.clear();
        var actual=reader.readCurrent();if(!actual.equals(after))throw new IllegalStateException("History live application diverged");
        search.refreshPeople(after.people().stream().map(OrganisationHistoryState.Person::id).toList());
        return actual;
    }
    private byte[] requireBlob(String digest){
        try{return blobs.require(digest);}catch(IllegalArgumentException exception){throw new IllegalStateException("Retained photo is invalid",exception);}
    }
    static <T>Map<UUID,T> index(List<T> values,Function<T,UUID> key){var result=new LinkedHashMap<UUID,T>();values.forEach(v->result.put(key.apply(v),v));return result;}
    static <T>Set<UUID> changed(Map<UUID,T> before,Map<UUID,T> after){var ids=new TreeSet<UUID>();ids.addAll(before.keySet());ids.addAll(after.keySet());ids.removeIf(id->Objects.equals(before.get(id),after.get(id)));return ids;}
}

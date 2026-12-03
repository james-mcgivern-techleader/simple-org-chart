package com.jm.simpleorgchart.personprofile;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.directory.DirectoryPersonUnavailableException;
import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import java.util.Map;

@Service
@Transactional(readOnly=true)
public class ProfilePhotoService {
    private final PersonPhotoRepository photos;
    private final PersonProfileRepository profiles;
    private final PersonFieldVisibilityRepository visibility;
    private final UserRepository users;
    private final OrganisationWriteGuard guard;
    private final DirectorySearchRefreshService search;
    private final PersonHistorySnapshotReader history;
    private final OrganisationHistoryBlobStore blobs;
    public ProfilePhotoService(PersonPhotoRepository photos,PersonProfileRepository profiles,PersonFieldVisibilityRepository visibility,
            UserRepository users,OrganisationWriteGuard guard,DirectorySearchRefreshService search,PersonHistorySnapshotReader history,OrganisationHistoryBlobStore blobs) {
        this.history=history;this.blobs=blobs;
        this.photos=photos;this.profiles=profiles;this.visibility=visibility;this.users=users;this.guard=guard;this.search=search;
    }
    public PersonPhoto directory(UUID personId) { return photos.findDirectoryPhoto(personId).orElseThrow(DirectoryPersonUnavailableException::new); }
    public PersonPhoto complete(UUID personId) { return photos.findById(personId).orElseThrow(PhotoUnavailable::new); }
    @Transactional
    public void replace(OrganisationChangeContext context,UUID personId,ProcessedPhoto photo) {
        var write=guard.lock(context);requireUser(personId);
        OrganisationHistoryBlobStore.validate(photo.digest(),photo.bytes());
        var current=photos.findById(personId);
        if(current.isPresent() && current.get().getDigest().equals(photo.digest())) return;
        var before=history.read(personId);
        ProfilePhotoHistoryEvent.PhotoReference old=current.map(p->reference(p.getDigest(),p.getBytes().length)).orElse(null);
        current.ifPresent(p->blobs.put(p.getDigest(),p.getBytes()));blobs.put(photo.digest(),photo.bytes());
        if(current.isPresent()) current.get().replace(photo); else photos.save(PersonPhoto.create(personId,photo));
        touch(personId);photos.flush();search.refreshPerson(personId);
        var after=history.read(personId);var intermediate=withPhoto(after,before.photo());
        PersonHistorySnapshotReader.recordProfile(write,before,intermediate,history.displayArguments(before,intermediate));
        var next=reference(photo.digest(),photo.bytes().length);
        write.record(old==null?new ProfilePhotoHistoryEvent.Added(intermediate,after,next,Map.of()):new ProfilePhotoHistoryEvent.Replaced(intermediate,after,old,next,Map.of()));
    }
    @Transactional
    public void delete(OrganisationChangeContext context,UUID personId) {
        var write=guard.lock(context);requireUser(personId);
        var current=photos.findById(personId);if(current.isEmpty())return;
        var before=history.read(personId);var old=reference(current.get().getDigest(),current.get().getBytes().length);
        blobs.put(current.get().getDigest(),current.get().getBytes());
        photos.deleteById(personId);
        visibility.deleteByPersonIdAndFieldDefinitionId(personId,SystemProfileField.PHOTO.id());
        touch(personId);photos.flush();visibility.flush();search.refreshPerson(personId);
        var after=history.read(personId);var intermediate=withPhoto(after,before.photo());
        PersonHistorySnapshotReader.recordProfile(write,before,intermediate,history.displayArguments(before,intermediate));
        write.record(new ProfilePhotoHistoryEvent.Deleted(intermediate,after,old,Map.of()));
    }
    private static ProfilePhotoHistoryEvent.PhotoReference reference(String digest,int size) {return new ProfilePhotoHistoryEvent.PhotoReference(new OrganisationHistoryState.PhotoDigest(digest),size);}
    private static OrganisationHistoryState.Person withPhoto(OrganisationHistoryState.Person p,OrganisationHistoryState.PhotoDigest photo) {
        return new OrganisationHistoryState.Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState(),p.profile(),p.customValues(),p.hiddenFields(),photo);
    }
    private void touch(UUID personId) {
        var profile=profiles.findById(personId).orElseGet(()->profiles.saveAndFlush(PersonProfile.create(personId)));
        profile.touch();profiles.flush();
    }
    private void requireUser(UUID personId) { if(!users.existsById(personId)) throw new UserNotFoundException(personId); }
    public static class PhotoUnavailable extends RuntimeException { }
}

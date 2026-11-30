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

@Service
@Transactional(readOnly=true)
public class ProfilePhotoService {
    private final PersonPhotoRepository photos;
    private final PersonProfileRepository profiles;
    private final PersonFieldVisibilityRepository visibility;
    private final UserRepository users;
    private final OrganisationWriteGuard guard;
    private final DirectorySearchRefreshService search;
    public ProfilePhotoService(PersonPhotoRepository photos,PersonProfileRepository profiles,PersonFieldVisibilityRepository visibility,
            UserRepository users,OrganisationWriteGuard guard,DirectorySearchRefreshService search) {
        this.photos=photos;this.profiles=profiles;this.visibility=visibility;this.users=users;this.guard=guard;this.search=search;
    }
    public PersonPhoto directory(UUID personId) { return photos.findDirectoryPhoto(personId).orElseThrow(DirectoryPersonUnavailableException::new); }
    public PersonPhoto complete(UUID personId) { return photos.findById(personId).orElseThrow(PhotoUnavailable::new); }
    @Transactional
    public void replace(UUID personId,ProcessedPhoto photo) {
        var write=guard.lock();requireUser(personId);
        var current=photos.findById(personId);
        if(current.isPresent() && current.get().getDigest().equals(photo.digest())) return;
        if(current.isPresent()) current.get().replace(photo); else photos.save(PersonPhoto.create(personId,photo));
        touch(personId);search.refreshPerson(personId);write.markChanged();
    }
    @Transactional
    public void delete(UUID personId) {
        var write=guard.lock();requireUser(personId);
        if(!photos.existsById(personId)) return;
        photos.deleteById(personId);
        visibility.deleteByPersonIdAndFieldDefinitionId(personId,SystemProfileField.PHOTO.id());
        touch(personId);search.refreshPerson(personId);write.markChanged();
    }
    private void touch(UUID personId) {
        var profile=profiles.findById(personId).orElseGet(()->profiles.saveAndFlush(PersonProfile.create(personId)));
        profile.touch();profiles.flush();
    }
    private void requireUser(UUID personId) { if(!users.existsById(personId)) throw new UserNotFoundException(personId); }
    public static class PhotoUnavailable extends RuntimeException { }
}

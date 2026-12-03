package com.jm.simpleorgchart.personprofile;

import java.util.*;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;

@Service
@Transactional(readOnly=true)
public class AdminPersonProfileService {
    private final UserRepository users;
    private final PositionRepository positions;
    private final PersonProfileService profiles;
    private final ProfileDocumentService documents;
    private final CustomProfileValueService custom;
    private final ProfileFieldDefinitionRepository definitions;
    private final ProfileFieldOptionRepository options;
    private final PersonPhotoRepository photos;
    private final OrganisationWriteGuard guard;
    private final DirectorySearchRefreshService search;
    private final EntityManager entities;
    private final PersonHistorySnapshotReader history;
    public AdminPersonProfileService(UserRepository users,PositionRepository positions,PersonProfileService profiles,
            ProfileDocumentService documents,CustomProfileValueService custom,ProfileFieldDefinitionRepository definitions,
            ProfileFieldOptionRepository options,PersonPhotoRepository photos,OrganisationWriteGuard guard,
            DirectorySearchRefreshService search,EntityManager entities,PersonHistorySnapshotReader history) {
        this.history=history;
        this.users=users;this.positions=positions;this.profiles=profiles;this.documents=documents;this.custom=custom;
        this.definitions=definitions;this.options=options;this.photos=photos;this.guard=guard;this.search=search;this.entities=entities;
    }
    @Transactional
    public AdminPersonProfileResponse get(UUID id) {guard.lock();profiles.getOrCreate(id);return document(requireUser(id));}
    @Transactional
    public AdminPersonProfileResponse replace(OrganisationChangeContext context,UUID id,AdminPersonProfileRequest request,String ifMatch) {
        String expected=ProfileEtag.require(ifMatch);
        var write=guard.lock(context);User user=requireUser(id);
        var before=document(user);
        if(!ProfileEtag.of(before).equals(expected))throw new ProfileEtag.StaleProfile();
        var email=EmailAddress.of(request.email());
        String name=request.fullName().strip();
        var commands=documents.validate(id,request.profile(),request.supplierName());
        // Removal validates every archived identifier before changing any stored data.
        custom.removeArchivedValues(context,id,request.archivedRemovals());
        var previous=history.read(user);
        if(!user.hasEffectiveProfile(name,request.supplierName()) || !user.getEmail().equals(email)) {
            user.replaceProfile(name,request.supplierName());user.synchronizeEmail(email);users.flush();
            write.record(new PersonHistoryEvent.DetailsChanged(previous,history.read(user),Map.of()));
        }
        documents.replace(context,id,request.profile(),commands,before.profile().version(),request.supplierName());
        entities.flush();var after=document(user);
        if(!before.equals(after)) {
            if(before.profile().version()==after.profile().version())profiles.touch(context,id);
            search.refreshPersonAndReports(id,user.getPositionId());entities.flush();after=document(user);
        }
        return after;
    }
    private User requireUser(UUID id) {return users.findById(id).orElseThrow(()->new UserNotFoundException(id));}
    private AdminPersonProfileResponse document(User user) {
        var p=profiles.read(user.getId());
        var standard=new StandardProfileCommand(p.preferredName(),p.pronouns(),p.location(),p.timeZone(),p.phone(),p.workingPattern(),
                p.responsibilities(),p.skills(),p.expertise(),p.links().stream().map(l->new StandardProfileCommand.Link(l.id(),l.type(),l.label(),l.url())).toList());
        var fields=definitions.findAll().stream().sorted(Comparator.comparing(ProfileFieldDefinition::getDisplayOrder).thenComparing(ProfileFieldDefinition::getId))
                .map(d->new AdminPersonProfileResponse.Definition(d.getId(),d.getStableKey(),d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),
                        d.getOrigin(),d.getSystemFieldShape(),d.getCustomFieldType(),d.isActive(),d.isUserHideable(),p.hiddenDefinitionIds().contains(d.getId()),d.getVersion(),
                        options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(d.getId()).stream()
                            .map(o->new ProfileFieldDefinitionResponse.Option(o.getId(),o.getLabel(),o.getDisplayOrder(),o.isActive(),o.getVersion())).toList())).toList();
        var profile=new AdminPersonProfileResponse.Profile(standard,custom.listAllValues(user.getId()),fields,p.hiddenDefinitionIds().stream().sorted().toList(),p.version(),
                photos.existsById(user.getId())?"/api/users/"+user.getId()+"/profile/photo":null);
        var position=user.getPositionId()==null?null:positions.findById(user.getPositionId()).orElseThrow();
        return new AdminPersonProfileResponse(user.getId(),user.getFullName(),user.getEmail().value(),user.getSupplierName(),user.getPositionId(),
                position==null?null:position.getManagerPositionId(),position==null?null:position.getTeamId(),position==null?null:position.getJobRole().getId(),
                user.getVersion(),position==null?null:position.getVersion(),profile);
    }
}

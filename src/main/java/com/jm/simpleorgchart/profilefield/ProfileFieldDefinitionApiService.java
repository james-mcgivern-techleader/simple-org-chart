package com.jm.simpleorgchart.profilefield;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(readOnly=true)
public class ProfileFieldDefinitionApiService {
    private final ProfileFieldDefinitionRepository definitions;
    private final ProfileFieldOptionRepository options;
    private final ProfileFieldCatalogue catalogue;
    private final CustomFieldDefinitionService custom;
    private final PersonFieldVisibilityRepository visibility;
    private final OrganisationWriteGuard guard;
    private final DirectorySearchRefreshService search;
    public ProfileFieldDefinitionApiService(ProfileFieldDefinitionRepository definitions,ProfileFieldOptionRepository options,
            ProfileFieldCatalogue catalogue,CustomFieldDefinitionService custom,PersonFieldVisibilityRepository visibility,
            OrganisationWriteGuard guard,DirectorySearchRefreshService search) {
        this.definitions=definitions;this.options=options;this.catalogue=catalogue;this.custom=custom;
        this.visibility=visibility;this.guard=guard;this.search=search;
    }
    @Transactional
    public List<ProfileFieldDefinitionResponse> list() {
        guard.lock();
        return definitions.findAll().stream().sorted(Comparator.comparing(ProfileFieldDefinition::getDisplayOrder)
                .thenComparing(ProfileFieldDefinition::getId)).map(this::response).toList();
    }
    @Transactional
    public ProfileFieldDefinitionResponse create(ProfileFieldDefinitionRequest request) {
        if(request.options().stream().anyMatch(o->o.id()!=null))throw new IllegalArgumentException("New options cannot have IDs");
        return response(custom.create(request.toCommand()));
    }
    @Transactional
    public ProfileFieldDefinitionResponse replace(UUID id,ProfileFieldDefinitionRequest request,String ifMatch) {
        var write=guard.lock();var d=require(id);check(d,ifMatch);
        boolean makesVisible=d.isUserHideable() && !request.userHideable();
        boolean deactivatesCustom=d.getOrigin()==ProfileFieldOrigin.CUSTOM && d.isActive() && !request.active();
        if((makesVisible || deactivatesCustom) && !Boolean.TRUE.equals(request.confirmVisibilityChange()))throw new ConfirmationRequired();
        if(d.getOrigin()==ProfileFieldOrigin.CUSTOM)return response(custom.replace(id,request.toCommand(),d.getVersion()));
        catalogue.require(id);
        if(!d.getStableKey().equals(request.stableKey()) || request.type()!=null || !d.getLabel().equals(request.label())
                || !Objects.equals(d.getHelpText(),request.helpText()) || !d.getDisplaySection().equals(request.displaySection())
                || d.getDisplayOrder()!=request.displayOrder() || !request.active() || !request.options().isEmpty())
            throw new IllegalArgumentException("System definition metadata is locked");
        if(d.isUserHideable()==request.userHideable())return response(d);
        d.replaceSystemHideability(request.userHideable());
        definitions.flush();
        if(!d.isUserHideable())visibility.deleteByFieldDefinitionId(id);
        search.refreshDefinition(id);write.markChanged();return response(d);
    }
    @Transactional
    public void delete(UUID id,String ifMatch) {
        guard.lock();var d=require(id);check(d,ifMatch);custom.delete(id,d.getVersion());
    }
    private ProfileFieldDefinition require(UUID id) {return definitions.findById(id).orElseThrow(Unavailable::new);}
    private ProfileFieldDefinitionResponse response(ProfileFieldDefinition d) {
        return ProfileFieldDefinitionResponse.from(d,options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(d.getId()));
    }
    static void requireTag(String tag) {
        if(tag==null)throw new MissingPrecondition();
        if(!tag.matches("\"field-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}-(?:0|[1-9][0-9]*)\""))
            throw new IllegalArgumentException("If-Match must contain one strong definition ETag");
    }
    private static void check(ProfileFieldDefinition d,String tag) {requireTag(tag);if(!ProfileFieldDefinitionResponse.etag(d).equals(tag))throw new Stale();}
    static final class MissingPrecondition extends RuntimeException { }
    static final class Stale extends RuntimeException { }
    static final class ConfirmationRequired extends RuntimeException { }
    static final class Unavailable extends RuntimeException { }
}

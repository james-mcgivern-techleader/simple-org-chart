package com.jm.simpleorgchart.profilefield;

import java.net.URI;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.core.Authentication;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;

@RestController
@RequestMapping(value="/api/profile-field-definitions",produces="application/json")
@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
public class ProfileFieldDefinitionController {
    private final ProfileFieldDefinitionApiService service;
    private final OrganisationChangeContextFactory contexts;
    public ProfileFieldDefinitionController(ProfileFieldDefinitionApiService service,OrganisationChangeContextFactory contexts) {this.service=service;this.contexts=contexts;}
    @GetMapping @Operation(operationId="listProfileFieldDefinitions")
    public List<ProfileFieldDefinitionResponse> list() {return service.list();}
    @PostMapping(consumes="application/json") @Operation(operationId="createProfileFieldDefinition")
    public ResponseEntity<ProfileFieldDefinitionResponse> create(Authentication authentication,@Valid @RequestBody ProfileFieldDefinitionRequest request) {
        var result=service.create(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),request);
        return ResponseEntity.created(URI.create("/api/profile-field-definitions/"+result.id())).eTag(result.etag()).body(result);
    }
    @PutMapping(value="/{definitionId}",consumes="application/json") @Operation(operationId="replaceProfileFieldDefinition")
    public ResponseEntity<ProfileFieldDefinitionResponse> replace(Authentication authentication,@PathVariable UUID definitionId,
            @Valid @RequestBody ProfileFieldDefinitionRequest request,@RequestHeader(value="If-Match",required=false) String tag) {
        ProfileFieldDefinitionApiService.requireTag(tag);var result=service.replace(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),definitionId,request,tag);
        return ResponseEntity.ok().eTag(result.etag()).body(result);
    }
    @DeleteMapping("/{definitionId}") @Operation(operationId="deleteProfileFieldDefinition")
    public ResponseEntity<Void> delete(Authentication authentication,@PathVariable UUID definitionId,@RequestHeader(value="If-Match",required=false) String tag) {
        ProfileFieldDefinitionApiService.requireTag(tag);service.delete(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),definitionId,tag);return ResponseEntity.noContent().build();
    }
}

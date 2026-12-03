package com.jm.simpleorgchart.personprofile;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.core.Authentication;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;

@RestController
@RequestMapping(value="/api/users/{personId}/profile",produces="application/json")
@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
public class AdminPersonProfileController {
    private final AdminPersonProfileService service;
    private final OrganisationChangeContextFactory contexts;
    public AdminPersonProfileController(AdminPersonProfileService service,OrganisationChangeContextFactory contexts) {this.service=service;this.contexts=contexts;}
    @GetMapping @Operation(operationId="getAdminPersonProfile")
    public ResponseEntity<AdminPersonProfileResponse> get(@PathVariable UUID personId) {return response(service.get(personId));}
    @PutMapping(consumes="application/json") @Operation(operationId="replaceAdminPersonProfile")
    public ResponseEntity<AdminPersonProfileResponse> replace(Authentication authentication,@PathVariable UUID personId,@Valid @RequestBody AdminPersonProfileRequest request,
            @RequestHeader(value="If-Match",required=false) String tag) {
        ProfileEtag.require(tag);return response(service.replace(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),personId,request,tag));
    }
    private static ResponseEntity<AdminPersonProfileResponse> response(AdminPersonProfileResponse value) {return ResponseEntity.ok().eTag(ProfileEtag.of(value)).body(value);}
}

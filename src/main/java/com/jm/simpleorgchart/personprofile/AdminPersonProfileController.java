package com.jm.simpleorgchart.personprofile;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value="/api/users/{personId}/profile",produces="application/json")
@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
public class AdminPersonProfileController {
    private final AdminPersonProfileService service;
    public AdminPersonProfileController(AdminPersonProfileService service) {this.service=service;}
    @GetMapping @Operation(operationId="getAdminPersonProfile")
    public ResponseEntity<AdminPersonProfileResponse> get(@PathVariable UUID personId) {return response(service.get(personId));}
    @PutMapping(consumes="application/json") @Operation(operationId="replaceAdminPersonProfile")
    public ResponseEntity<AdminPersonProfileResponse> replace(@PathVariable UUID personId,@Valid @RequestBody AdminPersonProfileRequest request,
            @RequestHeader(value="If-Match",required=false) String tag) {
        ProfileEtag.require(tag);return response(service.replace(personId,request,tag));
    }
    private static ResponseEntity<AdminPersonProfileResponse> response(AdminPersonProfileResponse value) {return ResponseEntity.ok().eTag(ProfileEtag.of(value)).body(value);}
}

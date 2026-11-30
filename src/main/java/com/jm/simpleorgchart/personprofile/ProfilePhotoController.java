package com.jm.simpleorgchart.personprofile;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import io.swagger.v3.oas.annotations.Operation;

@RestController
public class ProfilePhotoController {
    private final ProfilePhotoService service;
    private final ProfilePhotoProcessor processor;
    public ProfilePhotoController(ProfilePhotoService service,ProfilePhotoProcessor processor) { this.service=service;this.processor=processor; }
    @PutMapping("/api/profile/photo")
    @PreAuthorize("@localUserAuthorization.isKnown(authentication)")
    @Operation(operationId="replaceProfilePhoto")
    public ResponseEntity<Void> replace(Authentication authentication,HttpServletRequest request) throws IOException {
        service.replace(owner(authentication),processor.process(request.getInputStream(),request.getContentType(),request.getContentLengthLong()));
        return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/api/profile/photo")
    @PreAuthorize("@localUserAuthorization.isKnown(authentication)")
    @Operation(operationId="deleteProfilePhoto")
    public ResponseEntity<Void> delete(Authentication authentication) {
        service.delete(owner(authentication));return ResponseEntity.noContent().build();
    }
    @GetMapping(value="/api/profile/photo",produces=MediaType.IMAGE_JPEG_VALUE)
    @PreAuthorize("@localUserAuthorization.isKnown(authentication)")
    @Operation(operationId="getProfilePhoto")
    public ResponseEntity<byte[]> self(Authentication authentication,WebRequest request) { return response(service.complete(owner(authentication)),request); }
    @GetMapping(value="/api/users/{id}/profile/photo",produces=MediaType.IMAGE_JPEG_VALUE)
    @PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
    @Operation(operationId="getUserProfilePhoto")
    public ResponseEntity<byte[]> admin(@PathVariable UUID id,WebRequest request) { return response(service.complete(id),request); }
    public static ResponseEntity<byte[]> response(PersonPhoto photo,WebRequest request) {
        String etag="\""+photo.getDigest()+"\"";
        boolean unchanged=request.checkNotModified(etag);
        return ResponseEntity.status(unchanged?HttpStatus.NOT_MODIFIED:HttpStatus.OK)
                .contentType(MediaType.IMAGE_JPEG).header(HttpHeaders.CACHE_CONTROL,"private, no-cache")
                .header("X-Content-Type-Options","nosniff").eTag(etag).body(unchanged?null:photo.getBytes());
    }
    private static UUID owner(Authentication authentication) { return ((LocalOidcUser)authentication.getPrincipal()).localUserId(); }
}

package com.jm.simpleorgchart.personprofile;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.ServletException;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.MultipartFile;
import java.util.Set;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import io.swagger.v3.oas.annotations.Operation;
import com.jm.simpleorgchart.history.OrganisationChangeContext;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;

@RestController
public class ProfilePhotoController {
    private final ProfilePhotoService service;
    private final ProfilePhotoProcessor processor;
    private final OrganisationChangeContextFactory contexts;
    public ProfilePhotoController(ProfilePhotoService service,ProfilePhotoProcessor processor,OrganisationChangeContextFactory contexts) { this.service=service;this.processor=processor;this.contexts=contexts; }
    @PutMapping(value="/api/profile/photo",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@localUserAuthorization.isKnown(authentication)")
    @Operation(operationId="replaceProfilePhoto")
    public ResponseEntity<Void> replace(Authentication authentication,MultipartHttpServletRequest request,
            @RequestPart("photo") MultipartFile photo) {
        return upload(contexts.selfService((LocalOidcUser)authentication.getPrincipal(),null),owner(authentication),request,photo);
    }
    @PutMapping(value="/api/users/{id}/profile/photo",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
    @Operation(operationId="replaceUserProfilePhoto")
    public ResponseEntity<Void> replaceAdmin(Authentication authentication,@PathVariable UUID id,MultipartHttpServletRequest request,@RequestPart("photo") MultipartFile photo) {
        return upload(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),id,request,photo);
    }
    @DeleteMapping("/api/users/{id}/profile/photo")
    @PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
    @Operation(operationId="deleteUserProfilePhoto")
    public ResponseEntity<Void> deleteAdmin(Authentication authentication,@PathVariable UUID id) {service.delete(contexts.administrator((LocalOidcUser)authentication.getPrincipal(),null),id);return ResponseEntity.noContent().build();}
    private ResponseEntity<Void> upload(OrganisationChangeContext context,UUID id,MultipartHttpServletRequest request,MultipartFile photo) {
        if(request.getContentLengthLong()>ProfilePhotoProcessor.MAX_INPUT || photo.getSize()>ProfilePhotoProcessor.MAX_INPUT) {
            throw new ProfilePhotoProcessor.PhotoTooLarge();
        }
        if(!request.getMultiFileMap().keySet().equals(Set.of("photo")) || request.getFiles("photo").size()!=1
                || photo.getOriginalFilename()==null || photo.getOriginalFilename().isBlank()) throw invalidMultipart();
        try {
            var parts=request.getParts();
            // Check all servlet parts as well as the file map, including non-file form fields.
            if(!parts.isEmpty() && (parts.size()!=1 || parts.stream().anyMatch(part -> !"photo".equals(part.getName())
                    || part.getSubmittedFileName()==null || part.getSubmittedFileName().isBlank()))) throw invalidMultipart();
            try(var stream=photo.getInputStream()) {
                service.replace(context,id,processor.process(stream,photo.getContentType(),photo.getSize()));
            }
        } catch(IOException | ServletException exception) { throw invalidMultipart(); }
        return ResponseEntity.noContent().build();
    }
    private static ProfilePhotoProcessor.InvalidPhoto invalidMultipart() {
        return new ProfilePhotoProcessor.InvalidPhoto("Photo upload is invalid");
    }
    @DeleteMapping("/api/profile/photo")
    @PreAuthorize("@localUserAuthorization.isKnown(authentication)")
    @Operation(operationId="deleteProfilePhoto")
    public ResponseEntity<Void> delete(Authentication authentication) {
        service.delete(contexts.selfService((LocalOidcUser)authentication.getPrincipal(),null),owner(authentication));return ResponseEntity.noContent().build();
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

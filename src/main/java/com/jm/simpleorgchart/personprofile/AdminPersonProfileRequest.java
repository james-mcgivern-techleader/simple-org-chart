package com.jm.simpleorgchart.personprofile;

import java.util.List;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;

/** Active values are replaced; archives survive unless explicitly named in archivedRemovals. */
public record AdminPersonProfileRequest(@NotBlank @Size(max=200) String fullName,
        @NotBlank @Size(max=320) String email, @Size(max=200) String supplierName,
        ProfileDocumentRequest profile,List<ArchivedProfileValueRemoval> archivedRemovals) {
    public AdminPersonProfileRequest {
        profile=profile==null?ProfileDocumentRequest.empty():profile;
        archivedRemovals=archivedRemovals==null?List.of():List.copyOf(archivedRemovals);
    }
    @JsonAnySetter public void rejectUnknown(String key,Object value) {throw new IllegalArgumentException("Unknown administrator profile field");}
}

package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;
import com.jm.simpleorgchart.profilefield.*;

/** Complete administrative projection, never used by Directory. Structural fields are read-only context. */
public record AdminPersonProfileResponse(UUID id,String fullName,String email,String supplierName,
        UUID positionId,UUID managerPositionId,UUID teamId,UUID jobRoleId,long userVersion,Long positionVersion,Profile profile) {
    public record Profile(StandardProfileCommand standard,List<CustomProfileValue> customValues,
            List<Definition> definitions,List<UUID> hiddenDefinitionIds,long version,String photoUrl) { }
    public record Definition(UUID id,String stableKey,String label,String helpText,String displaySection,int displayOrder,
            ProfileFieldOrigin origin,SystemFieldShape systemFieldShape,CustomFieldType customFieldType,
            boolean active,boolean userHideable,boolean hiddenFromDirectory,long version,List<ProfileFieldDefinitionResponse.Option> options) { }
}

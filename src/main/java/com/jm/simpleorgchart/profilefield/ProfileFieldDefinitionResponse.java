package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.UUID;

public record ProfileFieldDefinitionResponse(UUID id, String stableKey, ProfileFieldOrigin origin,
        SystemFieldShape systemFieldShape, CustomFieldType customFieldType, String label, String helpText,
        String displaySection, int displayOrder, boolean active, boolean userHideable,
        boolean keyLocked, boolean typeLocked, boolean hideabilityLocked, boolean deletionLocked,
        long version, String etag, List<Option> options) {
    public record Option(UUID id,String label,int displayOrder,boolean active,long version) { }
    static ProfileFieldDefinitionResponse from(ProfileFieldDefinition d,List<ProfileFieldOption> options) {
        return new ProfileFieldDefinitionResponse(d.getId(),d.getStableKey(),d.getOrigin(),d.getSystemFieldShape(),d.getCustomFieldType(),
                d.getLabel(),d.getHelpText(),d.getDisplaySection(),d.getDisplayOrder(),d.isActive(),d.isUserHideable(),
                d.isKeyLocked(),d.isTypeLocked(),d.isHideabilityLocked(),d.isDeletionLocked(),d.getVersion(),etag(d),
                options.stream().map(o->new Option(o.getId(),o.getLabel(),o.getDisplayOrder(),o.isActive(),o.getVersion())).toList());
    }
    static String etag(ProfileFieldDefinition d) { return "\"field-"+d.getId()+"-"+d.getVersion()+"\""; }
}

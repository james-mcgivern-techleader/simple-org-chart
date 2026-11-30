package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonAnySetter;

/** Null optionIds removes an inactive definition value or inactive single selection; otherwise only named archived selections are removed. */
public record ArchivedProfileValueRemoval(UUID definitionId,List<UUID> optionIds) {
    @JsonAnySetter public void rejectUnknown(String key,Object value) {throw new IllegalArgumentException("Unknown archive removal field");}
}

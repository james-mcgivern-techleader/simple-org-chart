package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;

/** Complete ordered replacement; server-owned locks cannot be supplied by clients. */
public record ProfileFieldDefinitionRequest(
        @NotBlank @Size(max=100) String stableKey, CustomFieldType type,
        @NotBlank @Size(max=200) String label, @Size(max=1000) String helpText,
        @NotBlank @Size(max=32) String displaySection, @Min(0) int displayOrder,
        @NotNull Boolean active, @NotNull Boolean userHideable,
        Boolean confirmVisibilityChange, @NotNull List<@NotNull @Valid Option> options) {
    public record Option(UUID id, @NotBlank @Size(max=200) String label, @Min(0) int displayOrder, @NotNull Boolean active) {
        @JsonAnySetter public void rejectUnknown(String key,Object value) { throw new IllegalArgumentException("Unknown option field"); }
    }
    CustomFieldDefinitionCommand toCommand() {
        return new CustomFieldDefinitionCommand(stableKey.strip(),type,label,helpText,displaySection,displayOrder,active,userHideable,
                options.stream().map(o->new CustomFieldDefinitionCommand.Option(o.id(),o.label(),o.displayOrder(),o.active())).toList());
    }
    @JsonAnySetter public void rejectUnknown(String key,Object value) { throw new IllegalArgumentException("Unknown definition field"); }
}

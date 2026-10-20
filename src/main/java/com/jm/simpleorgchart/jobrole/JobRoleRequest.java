package com.jm.simpleorgchart.jobrole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JobRoleRequest(@NotBlank @Size(max = 200) String name) {
}

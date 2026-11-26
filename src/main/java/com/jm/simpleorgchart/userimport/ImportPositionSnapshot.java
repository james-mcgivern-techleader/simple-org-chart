package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public record ImportPositionSnapshot(UUID id, UUID managerPositionId, UUID teamId, UUID jobRoleId) {
}

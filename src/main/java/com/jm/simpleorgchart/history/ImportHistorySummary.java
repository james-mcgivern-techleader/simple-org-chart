package com.jm.simpleorgchart.history;

import java.util.Map;

/** Reviewed aggregate counts only: never file names, cell values, or person data. */
public record ImportHistorySummary(int rowCount, int createdPeople, int reviewedReplacements,
        int createdTeams, int recolouredTeams, int createdJobRoles, int createdPositions, int updatedPositions) {
    public ImportHistorySummary {
        if(rowCount<0||createdPeople<0||reviewedReplacements<0||createdTeams<0||recolouredTeams<0||createdJobRoles<0||createdPositions<0||updatedPositions<0)
            throw new IllegalArgumentException("Import counts must be nonnegative");
    }
    public Map<String,String> arguments(){return Map.of("rowCount",Integer.toString(rowCount),"createdPeople",Integer.toString(createdPeople),
            "reviewedReplacements",Integer.toString(reviewedReplacements),"createdTeams",Integer.toString(createdTeams),"recolouredTeams",Integer.toString(recolouredTeams),
            "createdJobRoles",Integer.toString(createdJobRoles),"createdPositions",Integer.toString(createdPositions),"updatedPositions",Integer.toString(updatedPositions));}
}

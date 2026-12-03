package com.jm.simpleorgchart.history.api;

import java.util.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState;

/** Complete flat graph: supports forests, deep reporting lines, vacancies and unassigned people. */
public record HistoricalOrgChartResponse(List<UUID> rootIds,List<Node> nodes,List<Person> people,List<Team> teams,List<JobRole> jobRoles) {
    public HistoricalOrgChartResponse { rootIds=List.copyOf(rootIds);nodes=List.copyOf(nodes);people=List.copyOf(people);teams=List.copyOf(teams);jobRoles=List.copyOf(jobRoles); }
    public record Node(UUID id,UUID managerPositionId,UUID occupantId,UUID teamId,UUID jobRoleId,String name,String occupancy) { }
    public record Person(UUID id,String fullName,String email,String supplierName,UUID positionId) { }
    public record Team(UUID id,String name,String colour) { }
    public record JobRole(UUID id,String name) { }
    public static HistoricalOrgChartResponse from(OrganisationHistoryState state) {
        var occupants=new HashMap<UUID,UUID>();var roleNames=new HashMap<UUID,String>();
        state.people().forEach(p->{if(p.positionId()!=null)occupants.put(p.positionId(),p.id());});
        state.jobRoles().forEach(r->roleNames.put(r.id(),r.name()));
        return new HistoricalOrgChartResponse(state.positions().stream().filter(p->p.managerPositionId()==null).map(p->p.id()).toList(),
                state.positions().stream().map(p->new Node(p.id(),p.managerPositionId(),occupants.get(p.id()),p.teamId(),p.jobRoleId(),roleNames.get(p.jobRoleId()),occupants.containsKey(p.id())?"OCCUPIED":"VACANT")).toList(),
                state.people().stream().map(p->new Person(p.id(),p.fullName(),p.email().value(),p.supplierName(),p.positionId())).toList(),
                state.teams().stream().map(t->new Team(t.id(),t.name(),t.colour())).toList(),
                state.jobRoles().stream().map(r->new JobRole(r.id(),r.name())).toList());
    }
}

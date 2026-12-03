package com.jm.simpleorgchart.history;

import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent.PersonShell;
import com.jm.simpleorgchart.setup.OrganisationWrite;

/** Converts the validated structural import outcome into concrete domain transitions. */
@Component
public class ImportHistoryRecorder {
    private final OrganisationHistoryStateReader reader;
    private final OrganisationHistoryCheckpointService checkpoints;
    public ImportHistoryRecorder(OrganisationHistoryStateReader reader,OrganisationHistoryCheckpointService checkpoints){this.reader=reader;this.checkpoints=checkpoints;}
    public OrganisationHistoryCheckpointService.PreparedImportCheckpoint capture(){return checkpoints.prepareImport();}
    public void record(OrganisationWrite write,OrganisationHistoryCheckpointService.PreparedImportCheckpoint before){
        var after=reader.readCurrent();var events=events(before.state(),after);
        if(events.isEmpty())return;
        // The snapshot was captured under the same write lock before the first live mutation.
        before.persist();
        events.forEach(write::record);
    }
    static List<OrganisationHistoryEvent> events(OrganisationHistoryState before,OrganisationHistoryState after){
        var events=new ArrayList<OrganisationHistoryEvent>();
        var oldTeams=index(before.teams(),Team::id);var oldRoles=index(before.jobRoles(),JobRole::id);
        var oldPositions=index(before.positions(),Position::id);var oldPeople=index(before.people(),Person::id);
        for(var team:after.teams()){
            var old=oldTeams.get(team.id());if(old==null)events.add(new TeamHistoryEvent.Created(team,Map.of()));
            else if(!old.equals(team))events.add(new TeamHistoryEvent.DetailsChanged(old,team,Map.of()));
        }
        for(var role:after.jobRoles()){
            var old=oldRoles.get(role.id());if(old==null)events.add(new JobRoleHistoryEvent.Created(role,Map.of()));
            else if(!old.equals(role))events.add(new JobRoleHistoryEvent.Renamed(old,role,Map.of()));
        }
        // Position parents may be forward references. Global graph invariants hold at change-set end.
        for(var position:after.positions()){
            var old=oldPositions.get(position.id());String name=roleName(after,position.jobRoleId());
            if(old==null){events.add(new PositionHistoryEvent.Created(position,Map.of("displayName",name)));continue;}
            if(!Objects.equals(old.managerPositionId(),position.managerPositionId())){
                var next=new Position(old.id(),position.managerPositionId(),old.teamId(),old.jobRoleId());
                events.add(new PositionHistoryEvent.ManagerChanged(old,next,labels(name,managerName(before,old.managerPositionId()),managerName(after,next.managerPositionId()))));old=next;
            }
            if(!Objects.equals(old.teamId(),position.teamId())){
                var next=new Position(old.id(),old.managerPositionId(),position.teamId(),old.jobRoleId());
                events.add(new PositionHistoryEvent.TeamChanged(old,next,labels(name,teamName(before,old.teamId()),teamName(after,next.teamId()))));old=next;
            }
            if(!old.jobRoleId().equals(position.jobRoleId()))events.add(new PositionHistoryEvent.JobRoleChanged(old,position,labels(name,roleName(before,old.jobRoleId()),name)));
        }
        for(var person:after.people()){
            var old=oldPeople.get(person.id());var current=PersonShell.of(person);
            if(old==null){events.add(new PersonHistoryEvent.Created(person,Map.of()));continue;}
            var shell=PersonShell.of(old);
            var details=new PersonShell(shell.id(),current.fullName(),current.email(),shell.positionId(),current.supplierName(),shell.roles(),shell.onboardingState());
            if(!shell.equals(details)){events.add(new PersonHistoryEvent.DetailsChanged(shell,details,Map.of()));shell=details;}
            var access=new PersonShell(shell.id(),shell.fullName(),shell.email(),shell.positionId(),shell.supplierName(),current.roles(),shell.onboardingState());
            if(!shell.equals(access)){events.add(new PersonHistoryEvent.RolesChanged(shell,access,Map.of()));shell=access;}
            if(!Objects.equals(shell.positionId(),current.positionId())){
                var assigned=new PersonShell(shell.id(),shell.fullName(),shell.email(),current.positionId(),shell.supplierName(),shell.roles(),shell.onboardingState());
                events.add(new PersonHistoryEvent.PositionChanged(shell,assigned,labels(person.fullName(),positionName(before,shell.positionId()),positionName(after,assigned.positionId()))));shell=assigned;
            }
            if(shell.onboardingState()!=current.onboardingState())events.add(new PersonHistoryEvent.OnboardingChanged(current.subject(),shell.onboardingState(),current.onboardingState(),Map.of()));
        }
        // Imports currently only add/replace structural facets. Fail closed on any unrepresented effect.
        if(!new OrganisationHistoryReducer().applyChangeSet(before,events).equals(after))throw new IllegalStateException("Import semantic events do not match the validated live state");
        return List.copyOf(events);
    }
    private static <T> Map<UUID,T> index(List<T> list,Function<T,UUID> id){var map=new HashMap<UUID,T>();list.forEach(v->map.put(id.apply(v),v));return map;}
    private static String roleName(OrganisationHistoryState state,UUID id){return state.jobRoles().stream().filter(r->r.id().equals(id)).findFirst().orElseThrow().name();}
    private static String teamName(OrganisationHistoryState state,UUID id){return id==null?"":state.teams().stream().filter(t->t.id().equals(id)).findFirst().orElseThrow().name();}
    private static String positionName(OrganisationHistoryState state,UUID id){return id==null?"":roleName(state,state.positions().stream().filter(p->p.id().equals(id)).findFirst().orElseThrow().jobRoleId());}
    private static String managerName(OrganisationHistoryState state,UUID id){return id==null?"":state.people().stream().filter(p->id.equals(p.positionId())).map(Person::fullName).findFirst().orElseGet(()->positionName(state,id));}
    private static Map<String,String> labels(String name,String before,String after){return Map.of("displayName",name,"previousReferenceDisplayName",before,"currentReferenceDisplayName",after);}
}

package com.jm.simpleorgchart.history.api;

import java.util.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState;

/** Lookup only in reconstructed historical snapshots; no current repository dependency. */
public final class HistoryReferenceLabels {
    private final Map<String,String> previous,current;
    private HistoryReferenceLabels(Map<String,String> previous,Map<String,String> current){this.previous=Map.copyOf(previous);this.current=Map.copyOf(current);}
    public static HistoryReferenceLabels empty(){return new HistoryReferenceLabels(Map.of(),Map.of());}
    public static HistoryReferenceLabels of(OrganisationHistoryState previous,OrganisationHistoryState current){return new HistoryReferenceLabels(labels(previous),labels(current));}
    public String label(String type,UUID id,boolean before){if(id==null)return "None";String key=type+":"+id;return (before?previous:current).getOrDefault(key,(before?current:previous).getOrDefault(key,type+" "+id));}
    private static Map<String,String> labels(OrganisationHistoryState state){
        Map<String,String> result=new HashMap<>();
        state.people().forEach(p->result.put("person:"+p.id(),p.fullName()));
        state.teams().forEach(t->result.put("team:"+t.id(),t.name()));
        state.jobRoles().forEach(r->result.put("job-role:"+r.id(),r.name()));
        state.fieldDefinitions().forEach(f->{result.put("profile-field:"+f.id(),f.label());f.options().forEach(o->result.put("option:"+o.id(),o.label()));});
        Map<UUID,String> occupants=new HashMap<>();state.people().forEach(p->{if(p.positionId()!=null)occupants.put(p.positionId(),p.fullName());});
        state.positions().forEach(p->{String role=result.get("job-role:"+p.jobRoleId());result.put("position:"+p.id(),role);result.put("manager:"+p.id(),occupants.getOrDefault(p.id(),role));});
        return result;
    }
}

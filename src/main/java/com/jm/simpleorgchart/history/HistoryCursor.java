package com.jm.simpleorgchart.history;

import java.util.*;

/** Logical action stacks, newest undo and next redo first; control records are never actions. */
public record HistoryCursor(long revision, UUID activeChangeSetId, UUID nextRedoChangeSetId,
        List<UUID> undoActions, List<UUID> redoActions) {
    public HistoryCursor { undoActions=List.copyOf(undoActions);redoActions=List.copyOf(redoActions); }

    public static HistoryCursor project(List<StoredOrganisationChangeSet> changes) {
        var known=new HashMap<UUID,StoredOrganisationChangeSet>();var undo=new ArrayDeque<UUID>();var redo=new ArrayDeque<UUID>();
        UUID active=null;long revision=-1;
        for(var change:changes) {
            if(change.revision()!=++revision)throw invalid();
            switch(change.kind()) {
                case BASELINE -> {if(revision!=0||active!=null)throw invalid();active=change.id();}
                case ORDINARY -> {if(!Objects.equals(active,change.parentChangeSetId()))throw invalid();active=change.id();undo.push(active);redo.clear();}
                case UNDO -> {
                    var target=known.get(change.undoesChangeSetId());
                    if(target==null||target.kind()!=OrganisationChangeKind.ORDINARY||undo.isEmpty()||!Objects.equals(active,target.id())||!Objects.equals(undo.peek(),target.id())||!Objects.equals(change.parentChangeSetId(),target.parentChangeSetId()))throw invalid();
                    undo.pop();redo.push(target.id());active=target.parentChangeSetId();
                }
                case REDO -> {
                    var target=known.get(change.redoesChangeSetId());
                    if(target==null||redo.isEmpty()||!redo.peek().equals(target.id())||!Objects.equals(active,target.parentChangeSetId())||!Objects.equals(change.parentChangeSetId(),target.parentChangeSetId()))throw invalid();
                    active=redo.pop();undo.push(active);
                }
            }
            known.put(change.id(),change);
        }
        if(active==null)throw invalid();
        return new HistoryCursor(revision,active,redo.peek(),List.copyOf(undo),List.copyOf(redo));
    }
    private static IllegalStateException invalid(){return new IllegalStateException("History action relationships are invalid");}
}

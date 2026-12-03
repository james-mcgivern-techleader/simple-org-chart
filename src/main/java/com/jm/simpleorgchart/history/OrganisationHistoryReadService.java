package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.history.api.*;

/** Read model has one database snapshot for the ledger, cursor and historical display labels. */
@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class OrganisationHistoryReadService {
    private final OrganisationHistoryStore store;
    private final OrganisationBaselineService baseline;
    private final OrganisationHistoryReplayService replay;
    private final OrganisationHistoryResponseFactory responses;
    private final int maxChanges,maxEvents;
    private final long maxBytes;
    private final OrganisationHistoryEventCodec codec=new OrganisationHistoryEventCodec();
    public OrganisationHistoryReadService(OrganisationHistoryStore store,OrganisationBaselineService baseline,OrganisationHistoryReplayService replay,OrganisationHistoryResponseFactory responses,
            @Value("${organisation.history.read.max-change-sets:100000}") int maxChanges,
            @Value("${organisation.history.read.max-events:100000}") int maxEvents,
            @Value("${organisation.history.read.max-bytes:67108864}") long maxBytes){
        this.store=store;this.baseline=baseline;this.replay=replay;this.responses=responses;this.maxChanges=maxChanges;this.maxEvents=maxEvents;this.maxBytes=maxBytes;
        if(maxChanges<1||maxEvents<1||maxBytes<1)throw new IllegalArgumentException("History read limits must be positive");
    }
    public HistoryHeadResponse head(){return view().head();}
    public HistoryPageResponse page(Long beforeRevision,int limit){
        if(limit<1||limit>OrganisationHistoryStore.MAX_PAGE_SIZE||beforeRevision!=null&&beforeRevision<0)throw new IllegalArgumentException("Invalid history page");
        var view=view();var budget=new EventBudget();var page=store.pageBeforeRevision(beforeRevision,limit);
        List<HistorySummaryResponse> summaries=new ArrayList<>();
        for(var change:page)summaries.add(responses.summary(change,events(change,budget),view.cursor()));
        Long next=page.isEmpty()||page.getLast().revision()==0?null:page.getLast().revision();
        return new HistoryPageResponse(summaries,next,view.head());
    }
    public HistoryDetailResponse detail(UUID id){
        // Authorization is enforced before this lookup, including for non-existent IDs.
        var change=store.findChangeSet(id).orElseThrow(HistoryNotFoundException::new);var view=view();
        var events=events(change,new EventBudget());
        try {
            var labels=events.isEmpty()?HistoryReferenceLabels.empty():HistoryReferenceLabels.of(replay.stateAt(Math.max(0,change.revision()-1)),replay.stateAt(change.revision()));
            return responses.detail(change,events,view.cursor(),view.head(),labels);
        }catch(IllegalArgumentException exception){throw new IllegalStateException("History projection is unavailable",exception);}
    }
    private View view(){
        // Integrity is checked after authorization so failures use the sanitized history error boundary.
        baseline.verifyEstablished();
        var stored=store.loadCursorSnapshot().orElseThrow(()->new IllegalStateException("History cursor is unavailable"));
        if(stored.cursor()==null||stored.organisationRevision()!=stored.cursor().revision())throw new IllegalStateException("History cursor is inconsistent");
        var latest=store.pageBeforeRevision(null,1);if(latest.isEmpty()||latest.getFirst().revision()!=stored.cursor().revision())throw new IllegalStateException("History head is inconsistent");
        var changes=new ArrayList<StoredOrganisationChangeSet>();long last=-1;
        while(last<stored.cursor().revision()){
            var page=store.pageAfterRevision(last,stored.cursor().revision());if(page.isEmpty())throw new IllegalStateException("History sequence is incomplete");
            if(page.size()>maxChanges-changes.size())throw new IllegalStateException("History read limit exceeded");
            changes.addAll(page);last=page.getLast().revision();
        }
        var projected=HistoryCursor.project(changes);
        if(!Objects.equals(projected.activeChangeSetId(),stored.cursor().activeChangeSetId())||!Objects.equals(projected.nextRedoChangeSetId(),stored.cursor().nextRedoChangeSetId()))throw new IllegalStateException("History cursor is inconsistent");
        return new View(projected,responses.head(projected,latest.getFirst().id()));
    }
    private List<EncodedHistoryEvent> events(StoredOrganisationChangeSet change,EventBudget budget){
        var result=new ArrayList<EncodedHistoryEvent>();int sequence=0;
        while(true){var page=store.pageEvents(change.id(),sequence-1);if(page.isEmpty())break;
            for(var row:page){if(row.sequence()!=sequence++)throw new IllegalStateException("History event sequence is incomplete");budget.charge(row.event());
                try{codec.decode(row.event());}catch(IllegalArgumentException exception){throw new IllegalStateException("History event is unavailable",exception);}result.add(row.event());}
        }
        if(change.kind()==OrganisationChangeKind.BASELINE?!result.isEmpty():result.isEmpty())throw new IllegalStateException("History event sequence is incomplete");
        return List.copyOf(result);
    }
    private final class EventBudget {
        private int count;private long bytes;
        void charge(EncodedHistoryEvent event){long size=event.payload().getBytes(StandardCharsets.UTF_8).length;if(++count>maxEvents||size>maxBytes-bytes)throw new IllegalStateException("History read limit exceeded");bytes+=size;}
    }
    private record View(HistoryCursor cursor,HistoryHeadResponse head){}
}

package com.jm.simpleorgchart.history.compare;

import java.io.OutputStream;
import java.time.Instant;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.api.*;
import tools.jackson.databind.json.JsonMapper;
import static com.jm.simpleorgchart.history.compare.HistoryComparisonException.Code.*;

/** Both resolutions and replays share one PostgreSQL snapshot, including during concurrent writes. */
@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class OrganisationHistoryCompareService {
    /** 10,000 people x (100 values + 100 visibility flags + 50 links + 200 tags), plus catalogue headroom. */
    public static final long DEFAULT_MAX_NESTED_ITEMS=5000000;
    public static final long MAX_NESTED_ITEMS=10000000;
    private static final Logger LOG=LoggerFactory.getLogger(OrganisationHistoryCompareService.class);
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryReplayService replay;
    private final JsonMapper json;
    private final int maxEntities;
    private final long maxNestedItems,maxBytes,maxElapsedMs;
    private final OrganisationHistoryDiffer differ=new OrganisationHistoryDiffer();
    public OrganisationHistoryCompareService(OrganisationHistoryStore store,OrganisationHistoryReplayService replay,JsonMapper json,
            @Value("${organisation.history.compare.max-entities:50000}") int maxEntities,
            @Value("${organisation.history.compare.max-nested-items:"+DEFAULT_MAX_NESTED_ITEMS+"}") long maxNestedItems,
            @Value("${organisation.history.compare.max-response-bytes:16777216}") long maxBytes,
            @Value("${organisation.history.compare.max-elapsed-ms:20000}") long maxElapsedMs) {
        this.store=store;this.replay=replay;this.json=json;this.maxEntities=maxEntities;this.maxNestedItems=maxNestedItems;this.maxBytes=maxBytes;this.maxElapsedMs=maxElapsedMs;
        if(maxEntities<1||maxEntities>50000||maxNestedItems<1||maxNestedItems>MAX_NESTED_ITEMS||maxBytes<1||maxBytes>16777216||maxElapsedMs<1)throw new IllegalArgumentException("Comparison budgets must fit the documented bounds");
    }
    public HistoryBoundariesResponse boundaries() {
        try {
            var first=store.findChangeSetAtRevision(0).orElseThrow(()->new HistoryComparisonException(HISTORY_INTEGRITY_ERROR));
            var last=store.pageBeforeRevision(null,1).getFirst();
            // Validate the permanent floor before advertising any available interval.
            replay.resolveAtOrBefore(first.committedAt());
            return new HistoryBoundariesResponse(boundary(first),boundary(last));
        } catch(HistoryComparisonException e){throw e;}catch(RuntimeException e){throw failure(e);}
    }
    public HistoryCompareResponse compare(Instant from,Instant to) {
        Objects.requireNonNull(from);Objects.requireNonNull(to);long started=System.nanoTime();long fromRevision=-1,toRevision=-1;int changes=0;
        try {
            var baseline=store.findChangeSetAtRevision(0).orElseThrow(()->new HistoryComparisonException(HISTORY_INTEGRITY_ERROR));
            if(from.isBefore(baseline.committedAt())||to.isBefore(baseline.committedAt()))throw new HistoryComparisonException(HISTORY_BEFORE_BASELINE);
            var left=resolve(from);var right=from.equals(to)?left:resolve(to);fromRevision=left.revision();toRevision=right.revision();
            var fromState=replay.stateAt(left.revision());checkState(fromState,started);
            var toState=left.revision()==right.revision()?fromState:replay.stateAt(right.revision());checkState(toState,started);
            var diff=differ.diff(fromState,toState);changes=diff.changes().size();
            var fromChart=HistoricalOrgChartResponse.from(fromState);
            var toChart=fromState==toState?fromChart:HistoricalOrgChartResponse.from(toState);
            var response=new HistoryCompareResponse(left,right,fromChart,toChart,diff);
            json.writeValue(new BoundedOutput(maxBytes),response);checkTime(started);
            return response;
        } catch(HistoryComparisonException e){throw e;}catch(RuntimeException e){throw failure(e);}
        finally {LOG.info("operation=compare fromRevision={} toRevision={} changeCount={} elapsedMs={}",fromRevision,toRevision,changes,(System.nanoTime()-started)/1_000_000);}
    }
    private HistoryBoundary resolve(Instant request){var resolved=replay.resolveAtOrBefore(request);return new HistoryBoundary(request,resolved.revision(),resolved.committedAt());}
    private static HistoryBoundary boundary(StoredOrganisationChangeSet change){return new HistoryBoundary(change.committedAt(),change.revision(),change.committedAt());}
    private void checkState(OrganisationHistoryState state,long started) {
        long entities=(long)state.people().size()+state.positions().size()+state.teams().size()+state.jobRoles().size()+state.fieldDefinitions().size();
        if(entities>maxEntities)throw new HistoryComparisonException(HISTORY_COMPARISON_LIMIT);
        // Nested values affect scan work, not the number of entities in either complete chart.
        long nested=0;
        for(var field:state.fieldDefinitions())nested=chargeNested(nested,field.options().size());
        for(var person:state.people()) {
            nested=chargeNested(nested,(long)person.customValues().size()+person.hiddenFields().size());
            var profile=person.profile();
            if(profile!=null)nested=chargeNested(nested,(long)profile.links().size()+profile.skills().size()+profile.expertise().size());
            for(var value:person.customValues())if(value instanceof com.jm.simpleorgchart.personprofile.CustomProfileValue.MultiSelect selected)nested=chargeNested(nested,selected.optionIds().size());
            checkTime(started);
        }
        checkTime(started);
    }
    private long chargeNested(long used,long count){if(count>maxNestedItems-used)throw new HistoryComparisonException(HISTORY_COMPARISON_LIMIT);return used+count;}
    private void checkTime(long started){if((System.nanoTime()-started)/1_000_000>=maxElapsedMs)throw new HistoryComparisonException(HISTORY_COMPARISON_LIMIT);}
    private static HistoryComparisonException failure(RuntimeException exception) {
        for(Throwable cause=exception;cause!=null;cause=cause.getCause()) {
            if(cause instanceof HistoryComparisonException comparison)return comparison;
            if("History replay blocked: REPLAY_LIMIT".equals(cause.getMessage()))return new HistoryComparisonException(HISTORY_COMPARISON_LIMIT);
        }
        return new HistoryComparisonException(HISTORY_INTEGRITY_ERROR);
    }
    /** Count serialized UTF-8 bytes without allocating another response-sized buffer. */
    private static final class BoundedOutput extends OutputStream {
        private final long limit;private long count;
        BoundedOutput(long limit){this.limit=limit;}
        @Override public void write(int b){add(1);}
        @Override public void write(byte[] b,int offset,int length){add(length);}
        private void add(long length){if(length>limit-count)throw new HistoryComparisonException(HISTORY_COMPARISON_LIMIT);count+=length;}
    }
}

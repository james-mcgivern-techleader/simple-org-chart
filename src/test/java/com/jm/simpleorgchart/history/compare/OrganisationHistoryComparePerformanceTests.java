package com.jm.simpleorgchart.history.compare;

import static org.assertj.core.api.Assertions.*;
import static com.jm.simpleorgchart.history.compare.CompareFixtures.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import tools.jackson.databind.json.JsonMapper;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;

@SpringBootTest @Sql(scripts="/history/reset-unclaimed.sql")
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class OrganisationHistoryComparePerformanceTests extends PostgresIntegrationTest {
    @Autowired OrganisationHistoryStore store;
    @Autowired OrganisationHistoryCompareService compare;
    @Autowired JsonMapper json;
    @Autowired PlatformTransactionManager transactions;
    @Test void representativeReplayAndTwoCompleteChartsFitTheMeasuredBudget(org.springframework.boot.test.system.CapturedOutput output) {
        var positions=new ArrayList<Position>();var people=new ArrayList<Person>();
        for(int i=0;i<5000;i++){positions.add(new Position(id(20000+i),i==0?null:id(20000+(i-1)/4),null,id(2)));people.add(person(100000+i,"Person "+i,id(20000+i)));}
        var base=state(people,positions,List.of(),List.of(new JobRole(id(2),"Engineer")),List.of());
        var time=Instant.parse("2026-01-01T00:00:00Z");var codec=new OrganisationHistoryEventCodec();
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            var parent=store.appendBaseline(id(1),"Owner",time,base);
            for(int n=1;n<=120;n++){
                var before=people.get(n-1);var after=person(100000+n-1,"Renamed "+(n-1),before.positionId());people.set(n-1,after);
                parent=store.appendChangeSet(new OrganisationChangeSetDraft(n,time.plusSeconds(n),id(1),"Owner",OrganisationChangeKind.ORDINARY,OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,parent.id(),null,null,Map.of()),List.of(codec.encode(new PersonHistoryEvent.DetailsChanged(before,after,Map.of()))));
                if(n==100)store.appendCheckpoint(n,CheckpointReason.PERIODIC,state(people,positions,List.of(),base.jobRoles(),List.of()));
            }
        });
        compare.compare(time,time.plusSeconds(120)); // Warm database, decoder, serializer and JIT once.
        long started=System.nanoTime();var response=compare.compare(time,time.plusSeconds(120));long millis=(System.nanoTime()-started)/1_000_000;
        int bytes=json.writeValueAsBytes(response).length;
        System.out.println("COMPARE_REPLAY_BASELINE nodes=5000 revisions=120 changes="+response.diff().changes().size()+" elapsedMs="+millis+" responseBytes="+bytes);
        assertThat(response.from().revision()).isZero();assertThat(response.to().revision()).isEqualTo(120);
        assertThat(response.fromChart().nodes()).hasSize(5000);assertThat(response.toChart().nodes()).hasSize(5000);assertThat(response.diff().changes()).hasSize(120);
        // Measured warm baseline 301ms / 4,463,531 bytes. Keep 10x timing headroom, <2x bytes.
        assertThat(bytes).isLessThan(8*1024*1024);assertThat(millis).isLessThan(3000);
        var diagnostics=output.getOut().lines().filter(line->line.contains("operation=compare ")).toList();
        assertThat(diagnostics).hasSize(2).allSatisfy(line->{assertThat(line).contains("fromRevision=0 toRevision=120 changeCount=120 elapsedMs=");assertThat(line).doesNotContain("Owner","Person","example.com","payload","Renamed");});
    }
    @Test void representativeTenThousandNodeComparisonIsBoundedAndDeterministic() {
        var positions=new ArrayList<Position>();var people=new ArrayList<Person>();var changed=new ArrayList<Person>();
        for(int i=0;i<10000;i++) {
            positions.add(new Position(id(20000+i),i==0?null:id(20000+(i-1)/4),null,id(2)));
            people.add(person(100000+i,"Person "+i,id(20000+i)));
            changed.add(person(100000+i,i%10==0?"Renamed "+i:"Person "+i,id(20000+i)));
        }
        var before=state(people,positions,List.of(),List.of(new JobRole(id(2),"Engineer")),List.of());var after=state(changed,positions,List.of(),before.jobRoles(),List.of());
        var differ=new OrganisationHistoryDiffer();differ.diff(before,after);
        long started=System.nanoTime();var result=differ.diff(before,after);long millis=(System.nanoTime()-started)/1_000_000;
        int bytes=JsonMapper.builder().build().writeValueAsBytes(result).length;
        System.out.println("COMPARE_BASELINE nodes=10000 changed=1000 elapsedMs="+millis+" diffBytes="+bytes);
        assertThat(result.changes()).hasSize(1000);assertThat(result.changedNodeIds()).hasSize(1000);
        assertThat(bytes).isLessThan(1024*1024);
        // Measured warm baseline 85ms; allow >10x headroom for shared CI contention.
        assertThat(millis).isLessThan(1000);
    }
}

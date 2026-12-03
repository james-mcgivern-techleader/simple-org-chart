package com.jm.simpleorgchart.history.compare;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.jm.simpleorgchart.history.compare.CompareFixtures.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.profilefield.*;
import tools.jackson.databind.json.JsonMapper;

/** Real comparison/projection/serialization; replay is isolated to test exact independent scan limits. */
class OrganisationHistoryCompareBudgetTests {
    private static final Instant TIME=Instant.parse("2026-01-01T00:00:00Z");

    @Test void chartAndNestedLimitsAreIndependentAndInclusive() {
        // Seven entities: 2 people + 2 positions + 1 role + 2 definitions.
        // 108 nested items: 2 people x (2 custom + 2 hidden + 10 links + 40 tags).
        var state=populated(2,2,true);
        var result=service(state,7,108).compare(TIME,TIME);
        assertThat(result.fromChart().people()).hasSize(2);assertThat(result.diff().changes()).isEmpty();
        assertThatThrownBy(()->service(state,6,108).compare(TIME,TIME)).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
        assertThatThrownBy(()->service(state,7,107).compare(TIME,TIME)).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
    }

    @Test void optionsAndSelectedMembershipsConsumeNestedWorkWithoutConsumingChartEntities() {
        var original=populated(1,1,true);var p=original.people().getFirst();
        var definition=new FieldDefinition(id(1000),"select",ProfileFieldOrigin.CUSTOM,null,CustomFieldType.MULTI_SELECT,"Select",null,"Profile",0,true,true,false,false,false,false,List.of(new FieldOption(id(300),"One",0,true),new FieldOption(id(301),"Two",1,true),new FieldOption(id(302),"Three",2,true)));
        var person=new Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState(),p.profile(),List.of(new CustomProfileValue.MultiSelect(definition.id(),List.of(id(300),id(301)))),p.hiddenFields(),null);
        var state=state(List.of(person),original.positions(),List.of(),original.jobRoles(),List.of(definition));
        // Four entities. Nested: 3 options + 1 custom value + 2 memberships + 1 hidden + 10 links + 40 tags.
        assertThat(service(state,4,57).compare(TIME,TIME).diff().changes()).isEmpty();
        assertThatThrownBy(()->service(state,4,56).compare(TIME,TIME)).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
    }

    @Test void configurationHasIndependentDocumentedCeilings() {
        var state=simple("Person");
        assertThatCode(()->service(state,50000,10000000)).doesNotThrowAnyException();
        assertThatThrownBy(()->service(state,50001,5000000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service(state,50000,10000001)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service(state,0,5000000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service(state,50000,0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void defaultNestedBudgetCoversTenThousandRichProfilesWithOneHundredActiveFields() {
        // Two fully populated tag lists, 50 links, 100 custom values and 100 hidden fields per person,
        // plus 100 definitions x 100 catalogue options. Membership-heavy/archived profiles have a separate ceiling.
        long representative=10000L*(100+100+50+100+100)+100L*100;
        assertThat(representative).isEqualTo(4510000L).isLessThanOrEqualTo(OrganisationHistoryCompareService.DEFAULT_MAX_NESTED_ITEMS);
        assertThat(OrganisationHistoryCompareService.DEFAULT_MAX_NESTED_ITEMS).isEqualTo(5000000L);
        assertThat(OrganisationHistoryCompareService.MAX_NESTED_ITEMS).isEqualTo(10000000L);
    }

    private OrganisationHistoryCompareService service(OrganisationHistoryState state,int entities,long nested) {
        var store=mock(OrganisationHistoryStore.class);var replay=mock(OrganisationHistoryReplayService.class);
        when(store.findChangeSetAtRevision(0)).thenReturn(Optional.of(new StoredOrganisationChangeSet(id(500),0,TIME,id(1),"Owner",OrganisationChangeKind.BASELINE,OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null,null,null,Map.of())));
        when(replay.resolveAtOrBefore(TIME)).thenReturn(new ResolvedHistoryBoundary(0,id(500),TIME));when(replay.stateAt(0)).thenReturn(state);
        return new OrganisationHistoryCompareService(store,replay,JsonMapper.builder().build(),entities,nested,16777216,20000);
    }
}

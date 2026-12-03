package com.jm.simpleorgchart.history.compare;

import static org.assertj.core.api.Assertions.*;
import static com.jm.simpleorgchart.history.compare.CompareFixtures.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.user.*;

class OrganisationHistoryDifferTests {
    final OrganisationHistoryDiffer differ=new OrganisationHistoryDiffer();

    @Test void excessiveDiffRowsFailExplicitlyInsteadOfTruncating() {
        var people=java.util.stream.IntStream.range(0,17000).mapToObj(n->person(100000+n,"Person "+n,null)).toList();
        var empty=state(List.of(),List.of(),List.of(),List.of(),List.of());var large=state(people,List.of(),List.of(),List.of(),List.of());
        assertThatThrownBy(()->differ.diff(empty,large)).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
    }

    @Test void everyCustomTypePreservesTypedValuesAndHistoricalDefinitionLabels() {
        var values=List.<CustomProfileValue>of(new CustomProfileValue.ShortText(id(100),"Short"),new CustomProfileValue.LongText(id(101),"Long"),new CustomProfileValue.Decimal(id(102),"1.25"),new CustomProfileValue.BooleanValue(id(103),true),new CustomProfileValue.CalendarDate(id(104),java.time.LocalDate.of(2026,1,2)),new CustomProfileValue.HttpsUrl(id(105),"https://example.com"),new CustomProfileValue.Email(id(106),"a@example.com"),new CustomProfileValue.Phone(id(107),"+44 20","4420"),new CustomProfileValue.SingleSelect(id(108),id(201)),new CustomProfileValue.MultiSelect(id(109),List.of(id(202),id(203))));
        var fields=values.stream().map(v->new FieldDefinition(v.definitionId(),"field"+v.definitionId(),ProfileFieldOrigin.CUSTOM,null,v.type(),"Label "+v.type(),null,"Profile",0,true,true,false,false,false,false,
            v instanceof CustomProfileValue.SingleSelect?List.of(new FieldOption(id(201),"One",0,true)):v instanceof CustomProfileValue.MultiSelect?List.of(new FieldOption(id(202),"Two",0,true),new FieldOption(id(203),"Three",1,true)):List.of())).toList();
        var base=simple("Person");var p=base.people().getFirst();var rich=new Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState(),null,values,List.of(),null);
        var before=state(base.people(),base.positions(),base.teams(),base.jobRoles(),fields);var after=state(List.of(rich),base.positions(),base.teams(),base.jobRoles(),fields);
        var diff=differ.diff(before,after);assertThat(diff.changes()).hasSize(10);
        assertThat(diff.changes()).allSatisfy(row->{assertThat(row.facetId()).isNotNull();assertThat(row.currentFacetLabel()).startsWith("Label ");assertThat(row.previous().type()).isEqualTo(OrganisationHistoryDiff.ValueType.ABSENT);});
        assertThat(diff.changes()).extracting(r->r.current().type().name()).containsExactlyInAnyOrder("SHORT_TEXT","LONG_TEXT","DECIMAL","BOOLEAN","DATE","HTTPS_URL","EMAIL","PHONE","SINGLE_SELECT","MULTI_SELECT");
        assertThat(diff.changes().get(8).current().references()).extracting(r->r.displayName()).containsExactly("One");
        assertThat(diff.changes().get(9).current().references()).extracting(r->r.displayName()).containsExactly("Two","Three");
    }

    @Test void deletedPeoplePositionsAndPhotosHaveExplicitAbsentSidesAndOnboardingAndLinkOrderAreVisible() {
        var base=simple("Person");var p=base.people().getFirst();
        var first=new StandardProfile(null,null,null,null,null,null,null,null,List.of(),List.of(),List.of(new ProfileLink(id(8),ProfileLinkType.OTHER,"Website","https://example.com",0)));
        var second=new StandardProfile(null,null,null,null,null,null,null,null,List.of(),List.of(),List.of(new ProfileLink(id(8),ProfileLinkType.OTHER,"Website","https://example.com",1)));
        var a=new Person(p.id(),p.fullName(),p.email(),p.positionId(),null,p.roles(),UserOnboardingState.PROVISIONED,first,List.of(),List.of(),new PhotoDigest("a".repeat(64)));
        var b=new Person(p.id(),p.fullName(),p.email(),p.positionId(),null,p.roles(),UserOnboardingState.COMPLETE,second,List.of(),List.of(),new PhotoDigest("b".repeat(64)));
        var before=state(List.of(a),base.positions(),base.teams(),base.jobRoles(),List.of());var after=state(List.of(b),base.positions(),base.teams(),base.jobRoles(),List.of());
        assertThat(differ.diff(before,after).changes()).extracting(r->r.field().name()).containsExactlyInAnyOrder("ONBOARDING","DISPLAY_ORDER","PHOTO");
        var removed=state(List.of(),List.of(),List.of(),List.of(),List.of());
        assertThat(differ.diff(before,removed).changes()).allSatisfy(row->assertThat(row.current().type()).isEqualTo(OrganisationHistoryDiff.ValueType.ABSENT));
    }

    @Test void completeChartPreservesForestsVacanciesUnassignedPeopleAndHistoricalCatalogueNames() {
        var chart=com.jm.simpleorgchart.history.api.HistoricalOrgChartResponse.from(state(List.of(person(1,"Owner",id(3)),person(7,"Unassigned",null)),List.of(new Position(id(3),null,null,id(2)),new Position(id(5),id(3),null,id(2)),new Position(id(6),null,null,id(2))),List.of(),List.of(new JobRole(id(2),"Historical role")),List.of()));
        assertThat(chart.rootIds()).containsExactly(id(3),id(6));assertThat(chart.nodes()).hasSize(3);assertThat(chart.people()).hasSize(2);
        assertThat(chart.nodes().get(1).managerPositionId()).isEqualTo(id(3));assertThat(chart.nodes().get(1).occupancy()).isEqualTo("VACANT");assertThat(chart.nodes().getFirst().occupantId()).isEqualTo(id(1));assertThat(chart.nodes()).extracting(n->n.name()).containsOnly("Historical role");
    }

    @Test void equalStatesHaveNoChangesAndNamesHaveStableTypedBeforeAndAfter() {
        assertThat(differ.diff(simple("Before"),simple("Before")).changes()).isEmpty();
        var result=differ.diff(simple("Before"),simple("After"));
        assertThat(result.changedNodeIds()).containsExactly(id(3));
        assertThat(result.changes()).hasSize(1);
        var row=result.changes().getFirst();
        assertThat(row.id()).isEqualTo("person:"+id(1)+":NAME");
        assertThat(row.field().name()).isEqualTo("NAME");
        assertThat(row.previous().values()).containsExactly("Before");
        assertThat(row.current().values()).containsExactly("After");
        assertThat(row.previousLabel()).isEqualTo("Before");assertThat(row.currentLabel()).isEqualTo("After");
    }

    @Test void structuralChangesRetainBothHistoricalReferencesAndVacancy() {
        var before=simple("Before");
        var after=state(List.of(person(1,"After",id(5))),List.of(new Position(id(3),id(5),null,id(6)),new Position(id(5),null,id(7),id(2))),List.of(new Team(id(7),"New team","#abcdef")),List.of(new JobRole(id(2),"Renamed role"),new JobRole(id(6),"Other role")),List.of());
        var result=differ.diff(before,after);
        assertThat(result.changedNodeIds()).containsExactly(id(3),id(5));
        assertThat(result.changes()).extracting(r->r.field().name()).contains("POSITION","MANAGER","TEAM","JOB_ROLE","OCCUPANT","VACANCY","EXISTS","NAME");
        var team=result.changes().stream().filter(r->r.subjectId().equals(id(3))&&r.field().name().equals("TEAM")).findFirst().orElseThrow();
        assertThat(team.previous().references().getFirst().displayName()).isEqualTo("Platform");assertThat(team.current().references()).isEmpty();
        var role=result.changes().stream().filter(r->r.subjectId().equals(id(3))&&r.field().name().equals("JOB_ROLE")).findFirst().orElseThrow();
        assertThat(role.previous().references().getFirst().displayName()).isEqualTo("Engineer");assertThat(role.current().references().getFirst().displayName()).isEqualTo("Other role");
        assertThat(differ.diff(after,before).changes()).allSatisfy(reverse->{
            var forward=result.changes().stream().filter(row->row.id().equals(reverse.id())).findFirst().orElseThrow();
            assertThat(reverse.previous()).isEqualTo(forward.current());assertThat(reverse.current()).isEqualTo(forward.previous());
        });
    }

    @Test void profileAndCatalogueFacetsAreTypedAndDoNotExposeDerivedPhoneDigits() {
        var definition=new FieldDefinition(id(9),"focus",ProfileFieldOrigin.CUSTOM,null,CustomFieldType.PHONE,"Focus",null,"Profile",0,true,true,false,false,false,false,List.of());
        var base=person(1,"Person",id(3));
        var profile=new StandardProfile("Preferred","they","London","Europe/London","+44 20","4420","Hybrid","Build",List.of("Java"),List.of("Tools"),List.of(new ProfileLink(id(8),ProfileLinkType.OTHER,"Website","https://example.com",0)));
        var rich=new Person(base.id(),"Changed",EmailAddress.of("changed@example.com"),base.positionId(),"Supplier",Set.of(UserRole.USER,UserRole.ADMIN),base.onboardingState(),profile,List.of(new CustomProfileValue.Phone(id(9),"+44 30","4430")),List.of(new HiddenField(id(9))),new PhotoDigest("a".repeat(64)));
        var before=state(List.of(base),List.of(new Position(id(3),null,null,id(2))),List.of(),simple("Person").jobRoles(),List.of(definition));
        var after=state(List.of(rich),before.positions(),List.of(),before.jobRoles(),List.of(definition));
        var result=differ.diff(before,after);
        assertThat(result.changes()).extracting(r->r.field().name()).contains("EMAIL","ROLES","SUPPLIER","PREFERRED_NAME","PRONOUNS","LOCATION","TIME_ZONE","PHONE","WORKING_PATTERN","RESPONSIBILITIES","SKILLS","EXPERTISE","LINK_URL","CUSTOM_VALUE","HIDDEN","PHOTO");
        var photo=result.changes().stream().filter(r->r.field().name().equals("PHOTO")).findFirst().orElseThrow();
        assertThat(photo.previous().type().name()).isEqualTo("ABSENT");assertThat(photo.current().type().name()).isEqualTo("PHOTO_DIGEST");assertThat(photo.current().values()).containsExactly("a".repeat(64));
        assertThat(result.toString()).doesNotContain("phoneDigits","4420","4430");
    }

    @Test void fieldAndOptionLifecycleRetainsIdentityOrderActivationAndLabels() {
        var one=new FieldDefinition(id(9),"language",ProfileFieldOrigin.CUSTOM,null,CustomFieldType.SINGLE_SELECT,"Language",null,"Profile",0,true,true,false,false,false,false,List.of(new FieldOption(id(10),"English",0,true)));
        var two=new FieldDefinition(id(9),"language",ProfileFieldOrigin.CUSTOM,null,CustomFieldType.SINGLE_SELECT,"Languages","Help","Details",1,false,false,true,true,true,true,List.of(new FieldOption(id(10),"French",1,false)));
        var base=simple("Person");var before=state(base.people(),base.positions(),base.teams(),base.jobRoles(),List.of(one));var after=state(base.people(),base.positions(),base.teams(),base.jobRoles(),List.of(two));
        var diff=differ.diff(before,after);
        assertThat(diff.changes()).extracting(r->r.field().name()).contains("NAME","HELP_TEXT","DISPLAY_SECTION","DISPLAY_ORDER","ACTIVE","USER_HIDEABLE","KEY_LOCKED","TYPE_LOCKED","HIDEABILITY_LOCKED","DELETION_LOCKED");
        assertThat(diff.changes().stream().filter(r->r.subjectType().equals("option"))).allSatisfy(r->{assertThat(r.subjectId()).isEqualTo(id(10));assertThat(r.previousLabel()).isEqualTo("English");assertThat(r.currentLabel()).isEqualTo("French");});
        assertThat(diff).isEqualTo(differ.diff(before,after));
        assertThat(diff.changes()).extracting(OrganisationHistoryDiff.Change::id).isSorted().doesNotHaveDuplicates();
    }
}

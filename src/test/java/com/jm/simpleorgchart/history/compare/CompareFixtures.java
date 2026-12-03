package com.jm.simpleorgchart.history.compare;

import java.util.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.user.*;

final class CompareFixtures {
    static UUID id(long n) { return new UUID(0,n); }
    static Person person(long n,String name,UUID position) {
        return new Person(id(n),name,EmailAddress.of("person"+n+"@example.com"),position,null,Set.of(UserRole.USER),UserOnboardingState.PROVISIONED,null,List.of(),List.of(),null);
    }
    static OrganisationHistoryState state(List<Person> people,List<Position> positions,List<Team> teams,List<JobRole> roles,List<FieldDefinition> fields) {
        return new OrganisationHistoryState(new CompletedSetup(id(1),id(2),null),people,positions,teams,roles,fields);
    }
    static OrganisationHistoryState simple(String name) {
        return state(List.of(person(1,name,id(3))),List.of(new Position(id(3),null,id(4),id(2))),List.of(new Team(id(4),"Platform","#123456")),List.of(new JobRole(id(2),"Engineer")),List.of());
    }
}

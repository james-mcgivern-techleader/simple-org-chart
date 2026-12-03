package com.jm.simpleorgchart.history.compare;

import java.util.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.*;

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
    static OrganisationHistoryState populated(int peopleCount,int fieldCount,boolean richProfile) {
        var fields=new ArrayList<FieldDefinition>();
        for(int f=0;f<fieldCount;f++)fields.add(new FieldDefinition(id(1000+f),"field"+f,ProfileFieldOrigin.CUSTOM,null,CustomFieldType.SHORT_TEXT,"Field "+f,null,"Profile",f,true,true,false,false,false,false,List.of()));
        var people=new ArrayList<Person>();var positions=new ArrayList<Position>();
        var values=fields.stream().map(f->(CustomProfileValue)new CustomProfileValue.ShortText(f.id(),"Value")).toList();
        var hidden=richProfile?fields.stream().map(f->new HiddenField(f.id())).toList():List.<HiddenField>of();
        var tags=java.util.stream.IntStream.range(0,20).mapToObj(n->"Tag "+n).toList();
        for(int n=0;n<peopleCount;n++) {
            var shell=person(100000+n,"Person "+n,id(20000+n));
            positions.add(new Position(shell.positionId(),n==0?null:id(20000+(n-1)/4),null,id(2)));
            var links=new ArrayList<ProfileLink>();
            if(richProfile)for(int link=0;link<10;link++)links.add(new ProfileLink(id(1000000L+n*10L+link),ProfileLinkType.OTHER,"Link "+link,"https://example.com/"+link,link));
            var profile=richProfile?new StandardProfile("Preferred","they","London","Europe/London","+44 20","4420","Hybrid","Build",tags,tags,links):null;
            people.add(new Person(shell.id(),shell.fullName(),shell.email(),shell.positionId(),shell.supplierName(),shell.roles(),shell.onboardingState(),profile,values,hidden,null));
        }
        return state(people,positions,List.of(),List.of(new JobRole(id(2),"Engineer")),fields);
    }
}

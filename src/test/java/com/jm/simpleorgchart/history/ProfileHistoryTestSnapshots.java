package com.jm.simpleorgchart.history;

import java.util.*;
import org.mockito.Mockito;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.user.*;

/** Real immutable snapshots over repository fixtures used by focused service tests. */
public final class ProfileHistoryTestSnapshots {
    private ProfileHistoryTestSnapshots() {}
    public static PersonHistorySnapshotReader profiles(PersonProfileRepository profiles,PersonFieldVisibilityRepository visibility,UserRepository users) {
        var reader=Mockito.mock(PersonHistorySnapshotReader.class);
        Mockito.lenient().when(reader.read(Mockito.any(UUID.class))).thenAnswer(call->{
            UUID id=call.getArgument(0);User user=users.findById(id).orElseGet(()->User.provision("Fixture",EmailAddress.of("fixture@example.com"),Set.of(UserRole.USER)));
            var p=profiles.findById(id).orElse(null);
            var standard=p==null?null:new OrganisationHistoryState.StandardProfile(p.getPreferredName(),p.getPronouns(),p.getLocation(),p.getTimeZone(),p.getPhone(),p.getPhoneDigits(),p.getWorkingPattern(),p.getResponsibilities(),p.getSkills(),p.getExpertise(),p.getLinks().stream().map(l->new OrganisationHistoryState.ProfileLink(l.getId(),l.getType(),l.getLabel(),l.getUrl(),l.getDisplayOrder())).toList());
            return new OrganisationHistoryState.Person(id,user.getFullName(),user.getEmail(),user.getPositionId(),user.getSupplierName(),user.getRoles(),user.getOnboardingState(),standard,List.of(),visibility.findAllByPersonId(id).stream().map(v->new OrganisationHistoryState.HiddenField(v.getFieldDefinitionId())).toList(),null);
        });return reader;
    }
    public static PersonHistorySnapshotReader people() {
        var reader=Mockito.mock(PersonHistorySnapshotReader.class);
        Mockito.lenient().when(reader.read(Mockito.any(User.class))).thenAnswer(call->person(call.getArgument(0)));
        Mockito.lenient().when(reader.retainForDeletion(Mockito.any(User.class))).thenAnswer(call->person(call.getArgument(0)));
        Mockito.lenient().doCallRealMethod().when(reader).recordDeletion(Mockito.any(),Mockito.any());return reader;
    }
    public static PersonHistorySnapshotReader empty() {
        var reader=Mockito.mock(PersonHistorySnapshotReader.class);
        Mockito.lenient().when(reader.read(Mockito.any(UUID.class))).thenAnswer(call->new OrganisationHistoryState.Person(call.getArgument(0),"Fixture",EmailAddress.of("fixture@example.com"),null,null,Set.of(UserRole.USER),UserOnboardingState.PROVISIONED,null,List.of(),List.of(),null));return reader;
    }
    private static OrganisationHistoryState.Person person(User p) {return new OrganisationHistoryState.Person(p.getId(),p.getFullName(),p.getEmail(),p.getPositionId(),p.getSupplierName(),p.getRoles(),p.getOnboardingState(),null,List.of(),List.of(),null);}
}

package com.jm.simpleorgchart.personprofile;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import com.jm.simpleorgchart.profilefield.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminPersonProfileApiComponentTests extends AdminProfileApiTestSupport {
    @Test void completeViewIncludesHiddenAndArchivedValuesButDirectoryRemainsFiltered()throws Exception {
        var active=field(CustomFieldType.SHORT_TEXT);var archived=field(CustomFieldType.SHORT_TEXT);var multi=field(CustomFieldType.MULTI_SELECT);
        var old=options.saveAndFlush(ProfileFieldOption.create(multi,"Old",0,true));var current=options.saveAndFlush(ProfileFieldOption.create(multi,"Current",1,true));
        custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(active.getId(),"HiddenMarker"),new CustomProfileValueCommand.ShortText(archived.getId(),"ArchiveMarker"),new CustomProfileValueCommand.MultiSelect(multi.getId(),List.of(old.getId(),current.getId()))));
        profiles.getOrCreate(person.getId());profiles.replaceDocument(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,"HiddenLocation",null,null,null,null,null,null,null),Set.of(active.getId(),SystemProfileField.LOCATION.id()),0,Set.of(active.getId()),null);
        jdbc.update("UPDATE profile_field_definition SET active=false WHERE id=?",archived.getId());jdbc.update("UPDATE profile_field_option SET active=false WHERE id=?",old.getId());
        as(admin,get(path())).andExpect(status().isOk()).andExpect(jsonPath("$.profile.standard.location").value("HiddenLocation"))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("HiddenMarker"))).andExpect(content().string(org.hamcrest.Matchers.containsString("ArchiveMarker")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString(old.getId().toString())))
            .andExpect(jsonPath("$.profile.definitions[?(@.stableKey == 'location')].hiddenFromDirectory").value(org.hamcrest.Matchers.contains(true)));
        String filtered=as(admin,get("/api/directory/people/"+person.getId())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(filtered).doesNotContain("HiddenMarker","HiddenLocation","ArchiveMarker",old.getId().toString());
        save(etag(),body(null,"[]","[]","[]")).andExpect(status().isOk());
        assertThat(custom.listAllValues(person.getId())).contains(new CustomProfileValue.ShortText(archived.getId(),"ArchiveMarker"),new CustomProfileValue.MultiSelect(multi.getId(),List.of(old.getId())));
        String removals="[{\"definitionId\":\""+archived.getId()+"\"},{\"definitionId\":\""+multi.getId()+"\",\"optionIds\":[\""+old.getId()+"\"]}]";
        save(etag(),body(null,"[]","[]",removals)).andExpect(status().isOk());assertThat(custom.listAllValues(person.getId())).isEmpty();
    }
    @Test void profileWritesAreAdminOnlyCsrfProtectedAndDoNotChangeOnboardingOrRoles()throws Exception {
        String tag=etag(),json=body("London","[]","[]","[]");
        as(person,get(path())).andExpect(status().isForbidden());
        as(person,put(path()).with(csrf()).header("If-Match",tag).contentType("application/json").content(json)).andExpect(status().isForbidden());
        as(admin,put(path()).header("If-Match",tag).contentType("application/json").content(json)).andExpect(status().isForbidden());
        as(admin,put(path()).with(csrf()).contentType("application/json").content(json)).andExpect(status().is(428));
        save(tag,json.replace("\"fullName\":","\"roles\":[\"ADMIN\"],\"fullName\":")).andExpect(status().isBadRequest());
        jdbc.update("UPDATE app_user SET onboarding_state='PROFILE_PENDING' WHERE id=?",person.getId());
        save(etag(),json).andExpect(status().isOk());
        assertThat(users.findById(person.getId()).orElseThrow().getOnboardingState().name()).isEqualTo("PROFILE_PENDING");
        assertThat(users.findById(person.getId()).orElseThrow().getRoles()).containsExactly(com.jm.simpleorgchart.user.UserRole.USER);
    }
    @Test void administratorPhotoCommandsUseProcessedBytesCompleteUrlAndCsrf()throws Exception {
        byte[] image=ProfilePhotoProcessorTests.fixture("png");
        var photo=new MockMultipartFile("photo","private-marker.png","image/png",image);
        as(person,multipart(HttpMethod.PUT,path()+"/photo").file(photo).with(photoCsrf())).andExpect(status().isForbidden());
        as(admin,multipart(HttpMethod.PUT,path()+"/photo").file(photo)).andExpect(status().isForbidden());
        as(admin,multipart(HttpMethod.PUT,path()+"/photo").file(photo).with(photoCsrf())).andExpect(status().isNoContent());
        as(admin,get(path())).andExpect(jsonPath("$.profile.photoUrl").value(path()+"/photo"));
        byte[] stored=as(admin,get(path()+"/photo")).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg")).andReturn().getResponse().getContentAsByteArray();
        assertThat(stored).isNotEqualTo(image);
        as(admin,multipart(HttpMethod.PUT,path()+"/photo").file(new MockMultipartFile("photo","private-marker.svg","image/png","private-content".getBytes())).with(photoCsrf())).andExpect(status().isBadRequest()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-"))));
        as(person,delete(path()+"/photo").with(photoCsrf())).andExpect(status().isForbidden());
        as(admin,delete(path()+"/photo")).andExpect(status().isForbidden());
        as(admin,delete(path()+"/photo").with(photoCsrf())).andExpect(status().isNoContent());
        as(admin,get(path()+"/photo")).andExpect(status().isNotFound());
    }
    @Test void explicitArchiveRemovalAcceptsImmutableTypedCommands() {
        var d=field(CustomFieldType.MULTI_SELECT);
        var old=options.saveAndFlush(ProfileFieldOption.create(d,"Archived",0,true));
        var current=options.saveAndFlush(ProfileFieldOption.create(d,"Current",1,true));
        custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.MultiSelect(d.getId(),List.of(old.getId(),current.getId()))));
        jdbc.update("UPDATE profile_field_option SET active=false WHERE id=?",old.getId());
        custom.removeArchivedValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new ArchivedProfileValueRemoval(d.getId(),List.of(old.getId()))));
        assertThat(custom.listAllValues(person.getId())).containsExactly(new CustomProfileValue.MultiSelect(d.getId(),List.of(current.getId())));
    }

}

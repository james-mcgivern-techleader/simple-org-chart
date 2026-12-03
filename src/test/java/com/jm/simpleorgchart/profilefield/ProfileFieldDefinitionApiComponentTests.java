package com.jm.simpleorgchart.profilefield;

import com.jm.simpleorgchart.personprofile.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProfileFieldDefinitionApiComponentTests extends AdminProfileApiTestSupport {
    String base="/api/profile-field-definitions";
    String request(ProfileFieldDefinition d,boolean hideable,boolean confirm) {
        return request(d,hideable,confirm,true);
    }
    String request(ProfileFieldDefinition d,boolean hideable,boolean confirm,boolean active) {
        return "{\"stableKey\":\""+d.getStableKey()+"\",\"type\":"+(d.getCustomFieldType()==null?"null":"\""+d.getCustomFieldType()+"\"")+",\"label\":\""+d.getLabel()+"\",\"displaySection\":\""+d.getDisplaySection()+"\",\"displayOrder\":"+d.getDisplayOrder()+",\"active\":"+active+",\"userHideable\":"+hideable+",\"confirmVisibilityChange\":"+confirm+",\"options\":[]}";
    }
    String tag(UUID id)throws Exception {
        var json=as(admin,get(base)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var rows=tools.jackson.databind.json.JsonMapper.builder().build().readTree(json);
        for(var row:rows)if(row.get("id").asString().equals(id.toString()))return row.get("etag").asString();
        throw new AssertionError("Missing field");
    }
    @Test void catalogueIncludesLockedSystemAndInactiveCustomOptionsAndOnlyAdminCanRead()throws Exception {
        var d=field(CustomFieldType.SINGLE_SELECT);var option=options.saveAndFlush(ProfileFieldOption.create(d,"Archived",0,false));
        as(admin,get(base)).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.stableKey == 'fullName')].hideabilityLocked").value(org.hamcrest.Matchers.contains(true)))
            .andExpect(content().string(org.hamcrest.Matchers.containsString(option.getId().toString())));
        as(person,get(base)).andExpect(status().isForbidden());
    }
    @Test void createRequiresHideabilityActiveAndEnforcesUniquenessAndSanitizedErrors()throws Exception {
        String json="{\"stableKey\":\"language\",\"type\":\"SHORT_TEXT\",\"label\":\"Language\",\"displaySection\":\"CUSTOM\",\"displayOrder\":1,\"active\":true,\"userHideable\":true,\"options\":[]}";
        as(admin,post(base).with(csrf()).contentType("application/json").content(json)).andExpect(status().isCreated()).andExpect(header().exists("ETag"));
        as(admin,post(base).with(csrf()).contentType("application/json").content(json)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROFILE_FIELD_CONFLICT"));
        for(String invalid:List.of(json.replace("\"userHideable\":true,",""),json.replace("\"active\":true","\"active\":false"),json.replace("\"label\":\"Language\"","\"label\":\""+"x".repeat(201)+"\"")))
            as(admin,post(base).with(csrf()).contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
    }
    @Test void hideabilityChangeRequiresConfirmationAndStaleAndNoOpDoNotMutate()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);
        custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"PrivateMarker")));
        profiles.getOrCreate(person.getId());
        profiles.replaceDocument(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,null,null,null,null,null,null,null,null),Set.of(d.getId()),0,Set.of(d.getId()),null);
        String tag=tag(d.getId());long revision=revision();
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,false,false))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VISIBILITY_CONFIRMATION_REQUIRED"));
        assertThat(revision()).isEqualTo(revision);
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,true,false))).andExpect(status().isOk()).andExpect(header().string("ETag",tag));
        assertThat(revision()).isEqualTo(revision);
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,false,true))).andExpect(status().isOk());
        assertThat(profiles.read(person.getId()).hiddenDefinitionIds()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).contains("PrivateMarker");
        long changed=revision();
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,true,true))).andExpect(status().isPreconditionFailed());
        as(admin,delete(base+"/"+d.getId()).with(csrf()).header("If-Match",tag)).andExpect(status().isPreconditionFailed());
        assertThat(revision()).isEqualTo(changed);
        as(admin,delete(base+"/"+d.getId()).with(csrf()).header("If-Match",tag(d.getId()))).andExpect(status().isConflict());
    }
    @Test void deactivationRequiresConfirmationBeforeAtomicVisibilityAndSearchCleanup()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);
        custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"DeactivationMarker")));
        profiles.getOrCreate(person.getId());
        profiles.replaceDocument(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,null,null,null,null,null,null,null,null),Set.of(d.getId()),0,Set.of(d.getId()),null);
        String tag=tag(d.getId());long revision=revision();
        String directoryBefore=jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId());
        String adminBefore=jdbc.queryForObject("SELECT admin_text FROM directory_person_search WHERE person_id=?",String.class,person.getId());

        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json")
                .content(request(d,true,false,false))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VISIBILITY_CONFIRMATION_REQUIRED"));

        assertThat(tag(d.getId())).isEqualTo(tag);
        assertThat(revision()).isEqualTo(revision);
        assertThat(definitions.findById(d.getId()).orElseThrow().isActive()).isTrue();
        assertThat(profiles.read(person.getId()).hiddenDefinitionIds()).contains(d.getId());
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).isEqualTo(directoryBefore);
        assertThat(jdbc.queryForObject("SELECT admin_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).isEqualTo(adminBefore).contains("DeactivationMarker");

        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json")
                .content(request(d,true,true,false))).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        assertThat(definitions.findById(d.getId()).orElseThrow().isActive()).isFalse();
        assertThat(profiles.read(person.getId()).hiddenDefinitionIds()).doesNotContain(d.getId());
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).doesNotContain("DeactivationMarker");
        assertThat(jdbc.queryForObject("SELECT admin_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).doesNotContain("DeactivationMarker");
        assertThat(revision()).isGreaterThan(revision);
    }
    @Test void optionalSystemPolicyCanChangeButStructuralHideabilityAndSystemMetadataAreLocked()throws Exception {
        var location=definitions.findById(SystemProfileField.LOCATION.id()).orElseThrow();
        profiles.getOrCreate(person.getId());profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,"HiddenLocation",null,null,null,null,null,null,null),Set.of(location.getId()),0);
        as(admin,put(base+"/"+location.getId()).with(csrf()).header("If-Match",tag(location.getId())).contentType("application/json").content(request(location,false,true))).andExpect(status().isOk());
        assertThat(profiles.read(person.getId()).hiddenDefinitionIds()).isEmpty();
        as(person,get("/api/profile")).andExpect(status().isOk());
        var full=definitions.findById(SystemProfileField.FULL_NAME.id()).orElseThrow();
        as(admin,put(base+"/"+full.getId()).with(csrf()).header("If-Match",tag(full.getId())).contentType("application/json").content(request(full,true,true))).andExpect(status().isBadRequest());
        as(admin,delete(base+"/"+full.getId()).with(csrf()).header("If-Match",tag(full.getId()))).andExpect(status().isBadRequest());
        as(admin,put(base+"/"+location.getId()).with(csrf()).header("If-Match",tag(location.getId())).contentType("application/json").content(request(location,false,true).replace("Location","Changed"))).andExpect(status().isBadRequest());
    }
    @Test void definitionMutationsEnforceCsrfAdminAndStrongPreconditions()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);String json=request(d,true,false),tag=tag(d.getId());
        for(var builder:List.of(post(base),put(base+"/"+d.getId()))) {
            as(admin,builder.header("If-Match",tag).contentType("application/json").content(json)).andExpect(status().isForbidden());
        }
        as(admin,delete(base+"/"+d.getId()).header("If-Match",tag)).andExpect(status().isForbidden());
        as(person,post(base).with(csrf()).contentType("application/json").content(json)).andExpect(status().isForbidden());
        as(person,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(json)).andExpect(status().isForbidden());
        as(person,delete(base+"/"+d.getId()).with(csrf()).header("If-Match",tag)).andExpect(status().isForbidden());
        as(admin,put(base+"/"+d.getId()).with(csrf()).contentType("application/json").content(json)).andExpect(status().is(428));
        for(String invalid:List.of("*","W/"+tag,tag+","+tag))as(admin,delete(base+"/"+d.getId()).with(csrf()).header("If-Match",invalid)).andExpect(status().isBadRequest());
        as(admin,delete(base+"/"+d.getId()).with(csrf()).header("If-Match",tag)).andExpect(status().isNoContent());
    }
    @Test void limitsApplyAtOneHundredActiveFieldsAndOptionsAndOptionsAreAnOrderedAggregate()throws Exception {
        var select=field(CustomFieldType.SINGLE_SELECT);
        String choices=java.util.stream.IntStream.range(0,100).mapToObj(i->"{\"label\":\"Choice "+i+"\",\"displayOrder\":"+(99-i)+",\"active\":true}").collect(java.util.stream.Collectors.joining(","));
        String json=request(select,true,false).replace("\"options\":[]","\"options\":["+choices+"]");
        String before=tag(select.getId());
        var response=as(admin,put(base+"/"+select.getId()).with(csrf()).header("If-Match",before).contentType("application/json").content(json))
            .andExpect(status().isOk()).andExpect(jsonPath("$.options.length()").value(100)).andExpect(jsonPath("$.options[0].label").value("Choice 99")).andReturn().getResponse();
        String after=response.getHeader("ETag");assertThat(after).isNotEqualTo(before);
        String tooMany=json.replace("\"options\":[","\"options\":[{\"label\":\"Overflow\",\"displayOrder\":100,\"active\":true},");
        as(admin,put(base+"/"+select.getId()).with(csrf()).header("If-Match",after).contentType("application/json").content(tooMany)).andExpect(status().isBadRequest());
        assertThat(tag(select.getId())).isEqualTo(after);
        for(int i=0;i<99;i++)field(CustomFieldType.SHORT_TEXT);
        as(admin,post(base).with(csrf()).contentType("application/json").content(request(select,true,false).replace(select.getStableKey(),"overflow").replace(select.getLabel(),"Overflow")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROFILE_FIELD_CONFLICT"));
    }
    @Test void replacingOptionsRetiresUsedOmissionsDeletesUnusedAndPreservesHistory()throws Exception {
        var d=field(CustomFieldType.SINGLE_SELECT);var used=options.saveAndFlush(ProfileFieldOption.create(d,"Used",0,true));
        var unused=options.saveAndFlush(ProfileFieldOption.create(d,"Unused",1,true));
        custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.SingleSelect(d.getId(),used.getId())));
        String tag=tag(d.getId());
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,true,false)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.options.length()").value(1)).andExpect(jsonPath("$.options[0].active").value(false));
        assertThat(options.existsById(unused.getId())).isFalse();
        assertThat(custom.listAllValues(person.getId())).containsExactly(new CustomProfileValue.SingleSelect(d.getId(),used.getId()));
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).doesNotContain("Used");
    }
    @Test void searchFailureRollsBackDefinitionVersionPolicyAndOverrides()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"PolicyRollbackMarker")));
        profiles.getOrCreate(person.getId());profiles.replaceDocument(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,null,null,null,null,null,null,null,null),Set.of(d.getId()),0,Set.of(d.getId()),null);
        String tag=tag(d.getId());long revision=revision();
        jdbc.execute("ALTER TABLE directory_person_search ADD CONSTRAINT task9_policy_failure CHECK (directory_text NOT LIKE '%PolicyRollbackMarker%')");
        try {
            assertThatThrownBy(()->as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(request(d,false,true))))
                .isInstanceOf(jakarta.servlet.ServletException.class);
            assertThat(tag(d.getId())).isEqualTo(tag);assertThat(revision()).isEqualTo(revision);
            assertThat(profiles.read(person.getId()).hiddenDefinitionIds()).contains(d.getId());
        } finally {jdbc.execute("ALTER TABLE directory_person_search DROP CONSTRAINT task9_policy_failure");}
    }

    @Test void authorizationRunsBeforeParsingUntrustedDefinitionBodies()throws Exception {
        as(person,post(base).with(csrf()).contentType("application/json").content("{private-invalid"))
            .andExpect(status().isForbidden());
        as(person,put(base+"/"+UUID.randomUUID()).with(csrf()).contentType("application/json").content("{private-invalid"))
            .andExpect(status().isForbidden());
    }

    @Test void normalizedDefinitionNoOpPreservesRevisionAndEtag()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);String tag=tag(d.getId());long revision=revision();
        String json=request(d,true,false).replace(d.getStableKey()," "+d.getStableKey()+" ").replace(d.getLabel()," "+d.getLabel()+" ");
        as(admin,put(base+"/"+d.getId()).with(csrf()).header("If-Match",tag).contentType("application/json").content(json))
            .andExpect(status().isOk()).andExpect(header().string("ETag",tag));
        assertThat(revision()).isEqualTo(revision);
    }

}

package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.*;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.user.*;

@SpringBootTest
@com.jm.simpleorgchart.ConfiguredApplicationTest
@AutoConfigureMockMvc
class ProfileConcurrencyComponentTests extends PostgresIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JobRoleRepository roles;
    @Autowired PositionRepository positions;
    @Autowired ProfileFieldDefinitionRepository definitions;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProfileFieldOptionRepository options;
    @Autowired CustomProfileValueService customValues;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean PositionService positionService;
    UUID personId;
    UUID roleId;
    RequestPostProcessor login;

    @BeforeEach void setup() {
        JobRole role = roles.saveAndFlush(JobRole.create("Engineer " + UUID.randomUUID()));
        roleId = role.getId();
        Position position = positions.saveAndFlush(Position.create(null, null, role));
        User user = User.create("Person", EmailAddress.of(UUID.randomUUID() + "@example.com"), position.getId(), Set.of(UserRole.USER));
        user.completeProfile();
        personId = users.saveAndFlush(user).getId();
        Instant now = Instant.now();
        var token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("iss", "https://issuer.example.test", "sub", personId.toString()));
        var principal = new LocalOidcUser(personId, new DefaultOidcUser(Set.of(() -> "ROLE_USER"), token));
        login = authentication(new OAuth2AuthenticationToken(principal, Set.of(() -> "ROLE_USER"), "simple-org-chart"));
    }

    @Test void twoTabsRejectStaleSaveAndNoOpPreservesAllRevisions() throws Exception {
        String original = etag();
        assertThat(original).matches("\"profile-[0-9a-f]{64}\"");
        String changed = save(original, body("Updated", "London", "[]", "[]")).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("ETag");
        assertThat(changed).isNotEqualTo(original);
        var before = revisions();
        save(original, body("Lost draft", "Paris", "[]", "[]")).andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.code").value("PROFILE_STALE"));
        assertThat(revisions()).isEqualTo(before);
        save(changed, body("Updated", " London ", "[]", "[]")).andExpect(status().isOk()).andExpect(header().string("ETag", changed));
        assertThat(revisions()).isEqualTo(before);
        mvc.perform(get("/api/profile").with(login)).andExpect(jsonPath("$.fullName").value("Updated"))
                .andExpect(jsonPath("$.profile.standard.location").value("London"));
    }

    @Test void invalidLateValueAndPrivacyNeverPersistEarlierChanges() throws Exception {
        var decimal = definitions.saveAndFlush(ProfileFieldDefinition.custom("budget-" + UUID.randomUUID(), "Budget " + UUID.randomUUID(), CustomFieldType.DECIMAL, true));
        String original = etag();
        var before = revisions();
        save(original, body("Should not persist", "London", "[{\"definitionId\":\"" + decimal.getId() + "\",\"type\":\"DECIMAL\",\"value\":\"1e3\"}]", "[]"))
                .andExpect(status().isBadRequest());
        assertThat(revisions()).isEqualTo(before);
        save(original, body("Should not persist", "London", "[]", "[\"" + SystemProfileField.FULL_NAME.id() + "\"]"))
                .andExpect(status().isBadRequest());
        assertThat(revisions()).isEqualTo(before);
        assertThat(etag()).isEqualTo(original);
        org.mockito.Mockito.verify(positionService, org.mockito.Mockito.never()).replace(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(positionService, org.mockito.Mockito.never()).create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test void ownerGetsHiddenValuesDefinitionsAndExactDecimals() throws Exception {
        var decimal = definitions.saveAndFlush(ProfileFieldDefinition.custom("budget-" + UUID.randomUUID(), "Budget " + UUID.randomUUID(), CustomFieldType.DECIMAL, true));
        save(etag(), body("Person", "London", "[{\"definitionId\":\"" + decimal.getId() + "\",\"type\":\"DECIMAL\",\"value\":\"12345678901234567890.1234567890\"}]", "[\"" + decimal.getId() + "\",\"" + SystemProfileField.LOCATION.id() + "\"]"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/profile").with(login)).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.standard.location").value("London"))
                .andExpect(jsonPath("$.profile.customValues[0].value").value("12345678901234567890.1234567890"))
                .andExpect(jsonPath("$.profile.definitions[?(@.stableKey == 'fullName')].userHideable").value(org.hamcrest.Matchers.contains(false)))
                .andExpect(jsonPath("$.profile.hiddenDefinitionIds", org.hamcrest.Matchers.hasSize(2)));
    }

    @Test void preconditionsAreCanonicalAndPutRemainsCsrfProtected() throws Exception {
        String current = etag();
        mvc.perform(put("/api/profile").with(login).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body("Person", null, "[]", "[]")))
                .andExpect(status().is(428));
        for (String invalid : new String[]{"*", "W/" + current, current + ", " + current, "\"profile-01\"", " " + current}) {
            save(invalid, body("Person", null, "[]", "[]")).andExpect(status().isBadRequest());
        }
        mvc.perform(put("/api/profile").with(login).header("If-Match", current).contentType(MediaType.APPLICATION_JSON).content(body("Person", null, "[]", "[]")))
                .andExpect(status().isForbidden());
        save(current, body("Person", null, "[]", "[]").replace("\"standard\":", "\"unknown\":true,\"standard\":"))
                .andExpect(status().isBadRequest());
    }

    @Test void decimalScaleRoundTripIsAnEffectiveNoOp() throws Exception {
        var decimal = definitions.saveAndFlush(ProfileFieldDefinition.custom("decimal-" + UUID.randomUUID(), "Decimal " + UUID.randomUUID(), CustomFieldType.DECIMAL, true));
        String custom = "[{\"definitionId\":\"" + decimal.getId() + "\",\"type\":\"DECIMAL\",\"value\":\"1.2\"}]";
        String saved = save(etag(), body("Person",null,custom,"[]")).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        assertThat(etag()).isEqualTo(saved);
        var before = revisions();
        save(saved, body("Person",null,custom,"[]")).andExpect(status().isOk()).andExpect(header().string("ETag",saved));
        assertThat(revisions()).isEqualTo(before);
    }

    @Test void inactiveDefinitionsAndChoicesAreNotEditableAndSurviveReplacement() throws Exception {
        var archived = definitions.saveAndFlush(ProfileFieldDefinition.custom("archive-" + UUID.randomUUID(), "Archive " + UUID.randomUUID(), CustomFieldType.SHORT_TEXT, true));
        var multi = definitions.saveAndFlush(ProfileFieldDefinition.custom("choices-" + UUID.randomUUID(), "Choices " + UUID.randomUUID(), CustomFieldType.MULTI_SELECT, true));
        var oldOption = options.saveAndFlush(ProfileFieldOption.create(multi,"Old",0,true));
        var activeOption = options.saveAndFlush(ProfileFieldOption.create(multi,"Current",1,true));
        customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId,java.util.List.of(new CustomProfileValueCommand.ShortText(archived.getId(),"Archive marker"),
                new CustomProfileValueCommand.MultiSelect(multi.getId(),java.util.List.of(oldOption.getId(),activeOption.getId()))));
        jdbc.update("UPDATE profile_field_definition SET active=false WHERE id=?",archived.getId());
        jdbc.update("UPDATE profile_field_option SET active=false WHERE id=?",oldOption.getId());
        String response=mvc.perform(get("/api/profile").with(login)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("Archive marker",archived.getId().toString(),oldOption.getId().toString()).contains(activeOption.getId().toString());
        save(etag(),body("Person",null,"[]","[]")).andExpect(status().isOk());
        assertThat(customValues.listAllValues(personId)).containsExactlyInAnyOrder(
                new CustomProfileValue.ShortText(archived.getId(),"Archive marker"),new CustomProfileValue.MultiSelect(multi.getId(),java.util.List.of(oldOption.getId())));
        save(etag(),body("Person",null,"[{\"definitionId\":\"" + multi.getId() + "\",\"type\":\"MULTI_SELECT\",\"optionIds\":[\"" + oldOption.getId() + "\"]}]","[]"))
                .andExpect(status().isBadRequest());
    }

    @Test void scalarWireTypesAndNestedUnknownFieldsFailBeforeWrites() throws Exception {
        var decimal = definitions.saveAndFlush(ProfileFieldDefinition.custom("decimal-" + UUID.randomUUID(), "Decimal " + UUID.randomUUID(), CustomFieldType.DECIMAL, true));
        var date = definitions.saveAndFlush(ProfileFieldDefinition.custom("date-" + UUID.randomUUID(), "Date " + UUID.randomUUID(), CustomFieldType.DATE, true));
        String tag=etag();
        save(tag,body("Person",null,"[{\"definitionId\":\"" + decimal.getId() + "\",\"type\":\"DECIMAL\",\"value\":1.2}]","[]")).andExpect(status().isBadRequest());
        save(tag,body("Person",null,"[{\"definitionId\":\"" + date.getId() + "\",\"type\":\"DATE\",\"value\":\"2026-99-99\"}]","[]")).andExpect(status().isBadRequest());
        save(tag,body("Person",null,"[]","[]").replace("\"location\":null","\"location\":null,\"unknown\":true")).andExpect(status().isBadRequest());
        assertThat(etag()).isEqualTo(tag);
    }

    @Test void searchRefreshFailureRollsBackEveryPartOfTheDocument() throws Exception {
        var text=definitions.saveAndFlush(ProfileFieldDefinition.custom("rollback-" + UUID.randomUUID(),"Rollback " + UUID.randomUUID(),CustomFieldType.SHORT_TEXT,true));
        String tag=etag();
        UUID replacementRole=roles.saveAndFlush(JobRole.create("Replacement " + UUID.randomUUID())).getId();
        var before=revisions();
        jdbc.execute("ALTER TABLE directory_person_search ADD CONSTRAINT task7_fail_search CHECK (NOT (admin_text LIKE '%RollbackCustom%' AND admin_text LIKE '%RollbackLocation%'))");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> save(tag,body("RollbackName","RollbackLocation",
                    "[{\"definitionId\":\"" + text.getId() + "\",\"type\":\"SHORT_TEXT\",\"value\":\"RollbackCustom\"}]","[\"" + text.getId() + "\"]").replace(roleId.toString(),replacementRole.toString())))
                    .isInstanceOf(jakarta.servlet.ServletException.class);
            assertThat(etag()).isEqualTo(tag);
            assertThat(revisions()).isEqualTo(before);
            assertThat(customValues.listAllValues(personId)).isEmpty();
        } finally { jdbc.execute("ALTER TABLE directory_person_search DROP CONSTRAINT task7_fail_search"); }
    }

    @Test void emptyMultiSelectDoesNotCreateAValueOrAdvanceRevision() throws Exception {
        var multi = definitions.saveAndFlush(ProfileFieldDefinition.custom("empty-" + UUID.randomUUID(),"Empty " + UUID.randomUUID(),CustomFieldType.MULTI_SELECT,true));
        String tag=etag();
        var before=revisions();
        save(tag,body("Person",null,"[{\"definitionId\":\"" + multi.getId() + "\",\"type\":\"MULTI_SELECT\",\"optionIds\":[]}]","[]"))
                .andExpect(status().isOk()).andExpect(header().string("ETag",tag));
        assertThat(revisions()).isEqualTo(before);
        assertThat(customValues.listAllValues(personId)).isEmpty();
    }

    @Test void multiSelectResponseAndEtagStayCanonicalAcrossReloadAndNoOp() throws Exception {
        var multi = definitions.saveAndFlush(ProfileFieldDefinition.custom("order-" + UUID.randomUUID(),"Order " + UUID.randomUUID(),CustomFieldType.MULTI_SELECT,true));
        var ids = java.util.stream.IntStream.range(0,4)
                .mapToObj(index -> options.saveAndFlush(ProfileFieldOption.create(multi,"Choice " + index,index,true)).getId())
                .sorted().toList();
        String selection = ids.reversed().stream().map(id -> "\"" + id + "\"").collect(java.util.stream.Collectors.joining(","));
        String request = body("Person",null,"[{\"definitionId\":\"" + multi.getId() + "\",\"type\":\"MULTI_SELECT\",\"optionIds\":[" + selection + "]}]","[]");
        var saved = save(etag(),request).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.customValues[0].optionIds").value(org.hamcrest.Matchers.contains(ids.stream().map(UUID::toString).toArray(String[]::new))))
                .andReturn().getResponse();
        String tag = saved.getHeader("ETag");
        mvc.perform(get("/api/profile").with(login)).andExpect(status().isOk())
                .andExpect(header().string("ETag",tag))
                .andExpect(jsonPath("$.profile.customValues[0].optionIds").value(org.hamcrest.Matchers.contains(ids.stream().map(UUID::toString).toArray(String[]::new))));
        var before = revisions();
        save(tag,request).andExpect(status().isOk()).andExpect(header().string("ETag",tag));
        assertThat(etag()).isEqualTo(tag);
        assertThat(revisions()).isEqualTo(before);
    }

    @Test void nullMultiSelectElementIsInvalidWithoutChangingAnyState() throws Exception {
        var multi = definitions.saveAndFlush(ProfileFieldDefinition.custom("null-" + UUID.randomUUID(),"Null " + UUID.randomUUID(),CustomFieldType.MULTI_SELECT,true));
        String tag = etag();
        var before = revisions();
        save(tag,body("Changed","London","[{\"definitionId\":\"" + multi.getId() + "\",\"type\":\"MULTI_SELECT\",\"optionIds\":[null]}]","[]"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(etag()).isEqualTo(tag);
        assertThat(revisions()).isEqualTo(before);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "{\"label\":\"Website\",\"url\":\"https://example.com\"}",
        "{\"type\":null,\"label\":\"Website\",\"url\":\"https://example.com\"}",
        "{\"type\":\"OTHER\",\"url\":\"https://example.com\"}",
        "{\"type\":\"OTHER\",\"label\":null,\"url\":\"https://example.com\"}",
        "{\"type\":\"OTHER\",\"label\":\"Website\"}",
        "{\"type\":\"OTHER\",\"label\":\"Website\",\"url\":null}"
    })
    void missingRequiredLinkFieldsAreInvalidWithoutChangingAnyState(String link) throws Exception {
        String tag = etag();
        var before = revisions();
        String request = body("Changed","London","[]","[]").replace("\"location\":\"London\"","\"location\":\"London\",\"links\":[" + link + "]");
        save(tag,request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(etag()).isEqualTo(tag);
        assertThat(revisions()).isEqualTo(before);
    }

    String etag() throws Exception { return mvc.perform(get("/api/profile").with(login)).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag"); }
    org.springframework.test.web.servlet.ResultActions save(String tag, String body) throws Exception {
        return mvc.perform(put("/api/profile").with(login).with(csrf()).header("If-Match", tag == null ? "\"missing\"" : tag).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    String body(String name, String location, String custom, String hidden) {
        return "{\"fullName\":\"" + name + "\",\"jobRoleId\":\"" + roleId + "\",\"profile\":{\"standard\":{\"location\":" + (location == null ? "null" : "\"" + location + "\"") + "},\"customValues\":" + custom + ",\"hiddenDefinitionIds\":" + hidden + "}}";
    }
    Map<String,Object> revisions() {
        return jdbc.queryForMap("SELECT u.full_name, u.row_version AS user_version, p.row_version AS position_version, coalesce(pp.row_version,0) AS profile_version, s.organisation_revision, d.directory_text, d.admin_text, (SELECT md5(string_agg(scope || chunk_number || source_text, '|' ORDER BY scope, chunk_number)) FROM directory_person_search_chunk c WHERE c.person_id=u.id) AS search_digest FROM app_user u JOIN org_position p ON p.id=u.position_id LEFT JOIN person_profile pp ON pp.person_id=u.id CROSS JOIN application_setup s LEFT JOIN directory_person_search d ON d.person_id=u.id WHERE u.id=?", personId);
    }
}

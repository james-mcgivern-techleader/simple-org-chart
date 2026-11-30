package com.jm.simpleorgchart.personprofile;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.*;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.*;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.user.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Sql(statements={"UPDATE application_setup SET owner_user_id=NULL,job_role_id=NULL,team_id=NULL,step='COMPLETE'", "DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role", "DELETE FROM profile_field_option", "DELETE FROM profile_field_definition WHERE origin='CUSTOM'", "UPDATE profile_field_definition SET user_hideable=true WHERE origin='SYSTEM' AND hideability_locked=false"})
public abstract class AdminProfileApiTestSupport extends PostgresIntegrationTest {
    @Autowired protected MockMvc mvc;
    @Autowired protected UserRepository users;
    @Autowired protected JobRoleRepository roles;
    @Autowired protected PositionRepository positions;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected ProfileFieldDefinitionRepository definitions;
    @Autowired protected ProfileFieldOptionRepository options;
    @Autowired protected CustomProfileValueService custom;
    @Autowired protected PersonProfileService profiles;
    protected User person, admin;
    @BeforeEach void fixture() {
        var role=roles.saveAndFlush(JobRole.create("Engineer"));
        person=person("Person",role,Set.of(UserRole.USER));
        admin=person("Admin",role,Set.of(UserRole.USER,UserRole.ADMIN));
    }
    private User person(String name,JobRole role,Set<UserRole> membership) {
        var position=positions.saveAndFlush(Position.create(null,null,role));
        var user=User.create(name,EmailAddress.of(name.toLowerCase()+"@example.test"),position.getId(),membership);
        user.completeProfile();return users.saveAndFlush(user);
    }
    protected RequestPostProcessor login(User actor) {
        Instant now=Instant.now();var token=new OidcIdToken("token",now,now.plusSeconds(300),Map.of("iss","https://issuer.example.test","sub",actor.getId().toString()));
        return oidcLogin().oidcUser(new LocalOidcUser(actor.getId(),new DefaultOidcUser(Set.of(),token)));
    }
    protected ResultActions as(User actor,AbstractMockHttpServletRequestBuilder<?> request)throws Exception{return mvc.perform(request.with(login(actor)));}
    protected String path(){return "/api/users/"+person.getId()+"/profile";}
    protected String etag()throws Exception{return as(admin,get(path())).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");}
    protected String body(String location,String values,String hidden,String removals) {
        return "{\"fullName\":\"Person\",\"email\":\"person@example.test\",\"profile\":{\"standard\":{\"location\":"+(location==null?"null":"\""+location+"\"")+"},\"customValues\":"+values+",\"hiddenDefinitionIds\":"+hidden+"},\"archivedRemovals\":"+removals+"}";
    }
    protected ResultActions save(String tag,String body)throws Exception{return as(admin,put(path()).with(csrf()).header("If-Match",tag).contentType("application/json").content(body));}
    protected ProfileFieldDefinition field(CustomFieldType type){return definitions.saveAndFlush(ProfileFieldDefinition.custom("custom-"+UUID.randomUUID(),"Custom "+UUID.randomUUID(),type,true));}
    protected long revision(){return jdbc.queryForObject("SELECT organisation_revision FROM application_setup",Long.class);}
    protected RequestPostProcessor photoCsrf()throws Exception {
        var cookie=mvc.perform(get("/api/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return request->{request.setCookies(cookie);request.addHeader("X-XSRF-TOKEN",cookie.getValue());return request;};
    }
}

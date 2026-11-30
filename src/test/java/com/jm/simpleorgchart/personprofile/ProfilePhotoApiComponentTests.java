package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.user.*;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Sql(statements={"UPDATE application_setup SET owner_user_id=NULL,job_role_id=NULL,team_id=NULL,step='COMPLETE'","DELETE FROM app_user","DELETE FROM org_position","DELETE FROM team","DELETE FROM job_role"})
class ProfilePhotoApiComponentTests extends PostgresIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired PositionService positions;
    @Autowired JobRoleService roles;
    @Autowired PersonProfileService profiles;
    @Autowired ProfilePhotoService photoService;
    @Autowired JdbcTemplate jdbc;
    User owner, reader, admin;
    byte[] image;
    @BeforeEach void fixture() throws Exception {
        UUID role=roles.create("Engineer").getId();
        owner=person("Owner",role,Set.of(UserRole.USER));reader=person("Reader",role,Set.of(UserRole.USER));admin=person("Admin",role,Set.of(UserRole.USER,UserRole.ADMIN));
        image=ProfilePhotoProcessorTests.fixture("png");
    }
    @Test void storesOnlyProcessedBytesAndServesDigestValidatedPrivatePhoto() throws Exception {
        upload(owner).andExpect(status().isNoContent());
        byte[] stored=jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId());
        assertThat(stored).isNotEqualTo(image).hasSizeLessThanOrEqualTo(192*1024);
        for(String path:List.of(directory(owner),"/api/profile/photo","/api/users/"+owner.getId()+"/profile/photo")) {
            User actor=path.startsWith("/api/users")?admin:owner;
            var response=as(actor,get(path)).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"))
                    .andExpect(header().string("X-Content-Type-Options","nosniff")).andExpect(header().string("Cache-Control","private, no-cache")).andReturn().getResponse();
            String etag=response.getHeader("ETag");assertThat(etag).matches("\"[0-9a-f]{64}\"");assertThat(response.getContentAsByteArray()).isEqualTo(stored);
            as(actor,get(path).header("If-None-Match",etag)).andExpect(status().isNotModified()).andExpect(content().bytes(new byte[0]));
            as(actor,get(path).header("If-None-Match","W/"+etag)).andExpect(status().isNotModified());
        }
        as(reader,get("/api/directory/people/"+owner.getId())).andExpect(jsonPath("$.summary.photoUrl").value(directory(owner)));
        as(reader,get("/api/directory/people")).andExpect(content().string(org.hamcrest.Matchers.containsString(directory(owner))));
        as(owner,get("/api/profile")).andExpect(jsonPath("$.profile.photoUrl").value("/api/profile/photo"));
    }
    @Test void identicalReplacementAndAbsentDeletePreserveRevisionsAndHiddenReplacementStaysHidden() throws Exception {
        upload(owner).andExpect(status().isNoContent());
        hidePhoto();
        long revision=revision(),version=profiles.read(owner.getId()).version();
        upload(owner).andExpect(status().isNoContent());assertThat(revision()).isEqualTo(revision);assertThat(profiles.read(owner.getId()).version()).isEqualTo(version);
        as(owner,get("/api/profile")).andExpect(jsonPath("$.profile.photoUrl").value("/api/profile/photo"))
                .andExpect(jsonPath("$.profile.hiddenDefinitionIds",org.hamcrest.Matchers.hasItem(SystemProfileField.PHOTO.id().toString())));
        byte[] jpeg=ProfilePhotoProcessorTests.fixture("jpeg");
        as(owner,put("/api/profile/photo").with(csrf()).contentType("image/jpeg").content(jpeg)).andExpect(status().isNoContent());
        assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).contains(SystemProfileField.PHOTO.id());
        as(owner,delete("/api/profile/photo").with(csrf())).andExpect(status().isNoContent());
        assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).doesNotContain(SystemProfileField.PHOTO.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_photo",Long.class)).isZero();
        revision=revision();version=profiles.read(owner.getId()).version();
        as(owner,delete("/api/profile/photo").with(csrf())).andExpect(status().isNoContent());
        assertThat(revision()).isEqualTo(revision);assertThat(profiles.read(owner.getId()).version()).isEqualTo(version);
    }
    @Test void directoryHidesMissingHiddenExcludedAndPositionlessPhotosEquallyEvenFromOwnerAndAdmin() throws Exception {
        upload(owner).andExpect(status().isNoContent());hidePhoto();
        User positionless=userRepository.saveAndFlush(User.provision("Positionless",EmailAddress.of("positionless@example.test"),Set.of(UserRole.USER)));
        upload(positionless).andExpect(status().isNoContent());
        upload(reader).andExpect(status().isNoContent());jdbc.update("UPDATE app_user SET onboarding_state='PROVISIONED' WHERE id=?",reader.getId());
        for(User actor:List.of(owner,admin)) {
            Set<String> bodies=new HashSet<>();
            for(UUID id:List.of(owner.getId(),reader.getId(),positionless.getId(),admin.getId(),UUID.randomUUID())) {
                bodies.add(as(actor,get("/api/directory/people/"+id+"/photo")).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString());
            }
            assertThat(bodies).hasSize(1);
            as(actor,get("/api/directory/people/"+owner.getId())).andExpect(jsonPath("$.summary.photoUrl").doesNotExist());
        }
        as(owner,get("/api/profile/photo")).andExpect(status().isOk());
        as(admin,get("/api/users/"+owner.getId()+"/profile/photo")).andExpect(status().isOk());
        as(owner,get("/api/users/"+owner.getId()+"/profile/photo")).andExpect(status().isForbidden());
        as(admin,get("/api/profile/photo")).andExpect(status().isNotFound());
    }
    @Test void rejectsUntrustedUploadsWithoutChangingStoragePrivacyRevisionOrLogs(CapturedOutput output) throws Exception {
        upload(owner).andExpect(status().isNoContent());hidePhoto();long revision=revision();
        byte[] before=jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId());
        as(owner,put("/api/profile/photo").with(csrf()).contentType("image/png").header("Content-Disposition","attachment; filename=private-filename-marker.svg").content("private-photo-marker"))
                .andExpect(status().isBadRequest()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-"))));
        assertThat(jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId())).isEqualTo(before);
        assertThat(revision()).isEqualTo(revision);assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).contains(SystemProfileField.PHOTO.id());
        assertThat(output.getAll()).doesNotContain("private-filename-marker","private-photo-marker");
    }
    @Test void storagePrivacyAndRevisionRollBackTogetherWhenSearchRefreshFails() throws Exception {
        upload(owner).andExpect(status().isNoContent());hidePhoto();
        long revision=revision(),version=profiles.read(owner.getId()).version();
        byte[] original=jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId());
        byte[] replacement=ProfilePhotoProcessorTests.fixture("jpeg");
        var processed=new ProfilePhotoProcessor().process(new java.io.ByteArrayInputStream(replacement),"image/jpeg",replacement.length);
        jdbc.execute("CREATE FUNCTION reject_photo_refresh() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''Search refresh unavailable''; END'");
        jdbc.execute("CREATE TRIGGER reject_photo_refresh BEFORE INSERT ON directory_person_search FOR EACH ROW EXECUTE FUNCTION reject_photo_refresh()");
        try {
            assertThatThrownBy(()->photoService.replace(owner.getId(),processed)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThatThrownBy(()->photoService.delete(owner.getId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId())).isEqualTo(original);
            assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).contains(SystemProfileField.PHOTO.id());
            assertThat(profiles.read(owner.getId()).version()).isEqualTo(version);assertThat(revision()).isEqualTo(revision);
        } finally {
            jdbc.execute("DROP TRIGGER reject_photo_refresh ON directory_person_search");jdbc.execute("DROP FUNCTION reject_photo_refresh()");
        }
    }
    @Test void csrfAndAuthenticationGuardMutationsAndSelfNeverTargetsAnotherPerson() throws Exception {
        mvc.perform(put("/api/profile/photo").with(csrf()).contentType("image/png").content(image)).andExpect(status().isUnauthorized());
        as(owner,put("/api/profile/photo").contentType("image/png").content(image)).andExpect(status().isForbidden());
        upload(owner).andExpect(status().isNoContent());
        as(owner,delete("/api/profile/photo")).andExpect(status().isForbidden());
        as(reader,delete("/api/profile/photo").with(csrf()).param("personId",owner.getId().toString())).andExpect(status().isNoContent());
        as(owner,get("/api/profile/photo")).andExpect(status().isOk());
        as(reader,get("/api/profile/photo")).andExpect(status().isNotFound());
    }
    private void hidePhoto(){var p=profiles.read(owner.getId());profiles.replaceStandard(owner.getId(),new StandardProfileCommand(null,null,null,null,null,null,null,List.of(),List.of(),List.of()),Set.of(SystemProfileField.PHOTO.id()),p.version());}
    private long revision(){return jdbc.queryForObject("SELECT organisation_revision FROM application_setup",Long.class);}
    private String directory(User u){return "/api/directory/people/"+u.getId()+"/photo";}
    private ResultActions upload(User actor)throws Exception{return as(actor,put("/api/profile/photo").with(csrf()).contentType("image/png").content(image));}
    private User person(String name,UUID role,Set<UserRole> membership){return users.create(new UserCommand(name,name.toLowerCase()+"@example.test",positions.create(new PositionCommand(null,null,role)).getId(),null,membership));}
    private ResultActions as(User actor,MockHttpServletRequestBuilder request)throws Exception {
        Instant now=Instant.parse("2026-11-30T12:00:00Z");var token=new OidcIdToken("token",now,now.plusSeconds(300),Map.of("iss","https://issuer.example.test","sub",actor.getId().toString()));
        return mvc.perform(request.with(oidcLogin().oidcUser(new LocalOidcUser(actor.getId(),new DefaultOidcUser(Set.of(),token)))));
    }
}

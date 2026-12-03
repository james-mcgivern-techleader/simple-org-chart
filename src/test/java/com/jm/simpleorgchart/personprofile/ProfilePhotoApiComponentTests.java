package com.jm.simpleorgchart.personprofile;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.user.*;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Sql(statements={"DELETE FROM app_user","DELETE FROM org_position","DELETE FROM team","DELETE FROM job_role"})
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
        UUID role=roles.create(administrator(), "Engineer").getId();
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
        as(owner,photo(jpeg,"image/jpeg").with(photoCsrf())).andExpect(status().isNoContent());
        assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).contains(SystemProfileField.PHOTO.id());
        as(owner,delete("/api/profile/photo").with(photoCsrf())).andExpect(status().isNoContent());
        assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).doesNotContain(SystemProfileField.PHOTO.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_photo",Long.class)).isZero();
        revision=revision();version=profiles.read(owner.getId()).version();
        as(owner,delete("/api/profile/photo").with(photoCsrf())).andExpect(status().isNoContent());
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
        as(owner,multipart(HttpMethod.PUT,"/api/profile/photo").file(new MockMultipartFile("photo","private-filename-marker.svg","image/png","private-photo-marker".getBytes())).with(photoCsrf()))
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
            assertThatThrownBy(()->photoService.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), owner.getId(),processed)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThatThrownBy(()->photoService.delete(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), owner.getId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(jdbc.queryForObject("SELECT image_bytes FROM person_photo WHERE person_id=?",byte[].class,owner.getId())).isEqualTo(original);
            assertThat(profiles.read(owner.getId()).hiddenDefinitionIds()).contains(SystemProfileField.PHOTO.id());
            assertThat(profiles.read(owner.getId()).version()).isEqualTo(version);assertThat(revision()).isEqualTo(revision);
        } finally {
            jdbc.execute("DROP TRIGGER reject_photo_refresh ON directory_person_search");jdbc.execute("DROP FUNCTION reject_photo_refresh()");
        }
    }
    @Test void csrfAndAuthenticationGuardMutationsAndSelfNeverTargetsAnotherPerson() throws Exception {
        mvc.perform(photo(image,"image/png").with(photoCsrf())).andExpect(status().isUnauthorized());
        as(owner,photo(image,"image/png")).andExpect(status().isForbidden());
        upload(owner).andExpect(status().isNoContent());
        as(owner,delete("/api/profile/photo")).andExpect(status().isForbidden());
        as(reader,delete("/api/profile/photo").with(photoCsrf()).param("personId",owner.getId().toString())).andExpect(status().isNoContent());
        as(owner,get("/api/profile/photo")).andExpect(status().isOk());
        as(reader,get("/api/profile/photo")).andExpect(status().isNotFound());
    }
    @Test void multipartRequiresOneFileAndRejectsMalformedEnvelopeWithoutLeakingNames(CapturedOutput output) throws Exception {
        var valid=new MockMultipartFile("photo","private-filename-marker.png","image/png",image);
        var text=new MockPart("photo","private-filename-marker".getBytes());
        for(var request:List.of(
                multipart(HttpMethod.PUT,"/api/profile/photo"),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(new MockMultipartFile("wrong","private-filename-marker.png","image/png",image)),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(valid).file(valid),
                multipart(HttpMethod.PUT,"/api/profile/photo").part(text),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(valid).part(text),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(valid).part(new MockPart("extra","private-filename-marker".getBytes())),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(new MockMultipartFile("photo","","image/png",image)),
                multipart(HttpMethod.PUT,"/api/profile/photo").file(new MockMultipartFile("photo","private-filename-marker.jpg","image/jpeg",image)),
                put("/api/profile/photo").contentType("multipart/form-data; boundary=broken").content("--broken\r\nprivate-filename-marker"),
                put("/api/profile/photo").contentType("image/png").content(image))) {
            as(owner,request.with(photoCsrf())).andExpect(status().isBadRequest())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-filename-marker"))));
        }
        assertThat(output.getAll()).doesNotContain("private-filename-marker");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_photo",Long.class)).isZero();
    }
    @Test void multipartRejectsOversizeFileAndEnvelopeWithSafe413(CapturedOutput output) throws Exception {
        var tooLarge=new byte[5*1024*1024+1];
        for(var request:List.of(
                photo(tooLarge,"image/png"),
                photo(image,"image/png").with(req->{req.setContent(new byte[5*1024*1024+1]);return req;}))) {
            as(owner,request.with(photoCsrf())).andExpect(status().isContentTooLarge())
                    .andExpect(jsonPath("$.code").value("PHOTO_TOO_LARGE"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-filename-marker"))));
        }
        assertThat(output.getAll()).doesNotContain("private-filename-marker");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM person_photo",Long.class)).isZero();
    }
    private org.springframework.test.web.servlet.request.RequestPostProcessor photoCsrf() throws Exception {
        var response=mvc.perform(get("/api/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        var cookie=response.getCookie("XSRF-TOKEN");
        return request->{request.setCookies(cookie);request.addHeader("X-XSRF-TOKEN",cookie.getValue());return request;};
    }
    private static org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder photo(byte[] bytes,String type) {
        return multipart(HttpMethod.PUT,"/api/profile/photo").file(new MockMultipartFile("photo","private-filename-marker",type,bytes));
    }
    private void hidePhoto(){var p=profiles.read(owner.getId());profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), owner.getId(),new StandardProfileCommand(null,null,null,null,null,null,null,List.of(),List.of(),List.of()),Set.of(SystemProfileField.PHOTO.id()),p.version());}
    private long revision(){return jdbc.queryForObject("SELECT organisation_revision FROM application_setup",Long.class);}
    private String directory(User u){return "/api/directory/people/"+u.getId()+"/photo";}
    private ResultActions upload(User actor)throws Exception{return as(actor,photo(image,"image/png").with(photoCsrf()));}
    private User person(String name,UUID role,Set<UserRole> membership){return users.create(administrator(), new UserCommand(name,name.toLowerCase()+"@example.test",positions.create(administrator(), new PositionCommand(null,null,role)).getId(),null,membership));}
    private ResultActions as(User actor,AbstractMockHttpServletRequestBuilder<?> request)throws Exception {
        Instant now=Instant.parse("2026-11-30T12:00:00Z");var token=new OidcIdToken("token",now,now.plusSeconds(300),Map.of("iss","https://issuer.example.test","sub",actor.getId().toString()));
        return mvc.perform(request.with(oidcLogin().oidcUser(new LocalOidcUser(actor.getId(),new DefaultOidcUser(Set.of(),token)))));
    }
}

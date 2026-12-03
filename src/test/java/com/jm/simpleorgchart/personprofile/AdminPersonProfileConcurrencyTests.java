package com.jm.simpleorgchart.personprofile;

import java.util.*;
import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.profilefield.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminPersonProfileConcurrencyTests extends AdminProfileApiTestSupport {
    @Test void staleSaveRejectsEveryPartAndNoOpPreservesRevisionsAndSearch()throws Exception {
        String original=etag();String request=body("London","[]","[]","[]");
        String changed=save(original,request).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        assertThat(changed).isNotEqualTo(original);
        long revision=revision(),version=profiles.read(person.getId()).version();
        save(original,body("Paris","[]","[]","[]").replace("Person","Lost draft")).andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("PROFILE_STALE"));
        save(changed,request.replace("London"," London ")).andExpect(status().isOk()).andExpect(header().string("ETag",changed));
        assertThat(revision()).isEqualTo(revision);assertThat(profiles.read(person.getId()).version()).isEqualTo(version);
        assertThat(jdbc.queryForObject("SELECT directory_text FROM directory_person_search WHERE person_id=?",String.class,person.getId())).contains("London").doesNotContain("Paris","Lost draft");
    }
    @Test void invalidArchiveRemovalAndLateValidationRollBackAllValues()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"Original")));
        String tag=etag();long revision=revision();
        save(tag,body("Changed","[]","[]","[{\"definitionId\":\""+d.getId()+"\"}]")).andExpect(status().isBadRequest());
        save(tag,body("Changed","[]","[]","[{\"definitionId\":\""+UUID.randomUUID()+"\"}]")).andExpect(status().isBadRequest());
        save(tag,body("Changed","[]","[\""+SystemProfileField.FULL_NAME.id()+"\"]","[]")).andExpect(status().isBadRequest());
        assertThat(etag()).isEqualTo(tag);assertThat(revision()).isEqualTo(revision);
        assertThat(custom.listAllValues(person.getId())).containsExactly(new CustomProfileValue.ShortText(d.getId(),"Original"));
    }
    @Test void archivedRemovalWithStaleTagPreservesHistoryAndOwnerEditsInvalidateAdminTag()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"History")));
        jdbc.update("UPDATE profile_field_definition SET active=false WHERE id=?",d.getId());
        String tag=etag();var p=profiles.read(person.getId());profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),new StandardProfileCommand(null,null,"Owner change",null,null,null,null,null,null,null),Set.of(),p.version());
        save(tag,body(null,"[]","[]","[{\"definitionId\":\""+d.getId()+"\"}]")).andExpect(status().isPreconditionFailed());
        assertThat(custom.listAllValues(person.getId())).containsExactly(new CustomProfileValue.ShortText(d.getId(),"History"));
    }
    @Test void simultaneousSavesAllowOneWinnerWithoutLostUpdates()throws Exception {
        String tag=etag();long revision=revision();
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=executor.submit(()->{start.await();return save(tag,body("First","[]","[]","[]")).andReturn().getResponse().getStatus();});
            var second=executor.submit(()->{start.await();return save(tag,body("Second","[]","[]","[]")).andReturn().getResponse().getStatus();});
            start.countDown();
            assertThat(List.of(first.get(15,java.util.concurrent.TimeUnit.SECONDS),second.get(15,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,412);
        }
        assertThat(profiles.read(person.getId()).location()).isIn("First","Second");assertThat(revision()).isEqualTo(revision+1);
    }
    @Test void failedSearchRollsBackIdentityStandardCustomAndArchiveRemoval()throws Exception {
        var d=field(CustomFieldType.SHORT_TEXT);custom.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(),List.of(new CustomProfileValueCommand.ShortText(d.getId(),"History")));
        jdbc.update("UPDATE profile_field_definition SET active=false WHERE id=?",d.getId());
        String tag=etag();long revision=revision();
        jdbc.execute("ALTER TABLE directory_person_search ADD CONSTRAINT task9_profile_failure CHECK (admin_text NOT LIKE '%ProfileRollbackMarker%')");
        try {
            assertThatThrownBy(()->save(tag,body("ProfileRollbackMarker","[]","[]","[{\"definitionId\":\""+d.getId()+"\"}]").replace("Person","UpdatedName")))
                .isInstanceOf(jakarta.servlet.ServletException.class);
            assertThat(etag()).isEqualTo(tag);assertThat(revision()).isEqualTo(revision);
            assertThat(custom.listAllValues(person.getId())).containsExactly(new CustomProfileValue.ShortText(d.getId(),"History"));
        } finally {jdbc.execute("ALTER TABLE directory_person_search DROP CONSTRAINT task9_profile_failure");}
    }

}

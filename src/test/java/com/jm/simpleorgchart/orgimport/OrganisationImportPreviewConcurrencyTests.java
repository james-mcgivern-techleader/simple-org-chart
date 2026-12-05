package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.jm.simpleorgchart.orgimport.OrganisationImportPreviewServiceTests.*;
import java.util.concurrent.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class OrganisationImportPreviewConcurrencyTests {
 @ParameterizedTest @ValueSource(booleans = {false, true})
 void lateRegenerationOrReturnCannotOverwriteLaterUpload(boolean returnToDraft) throws Exception {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup();
  var preview = fixture.generate(fixture.resolved()); var tag = fixture.previewTag(preview);
  var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
  when(fixture.reader.read()).thenAnswer(invocation -> { entered.countDown(); assertThat(release.await(5, TimeUnit.SECONDS)).isTrue(); return snapshot(12, "#2563eb"); });
  try (var executor = Executors.newSingleThreadExecutor()) {
   var pending = executor.submit(() -> returnToDraft ? fixture.service.returnToDraft(ACTOR, preview.id(), tag) : fixture.service.revalidate(ACTOR, preview.id(), tag));
   assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
   var newer = OrganisationImportDraftServiceTests.draft(ACTOR); fixture.session.replace(newer); release.countDown();
   assertThatThrownBy(() -> pending.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
   assertThat(fixture.session.current(ACTOR)).contains(newer);
  } finally { release.countDown(); }
 }
 @Test void latePreviewGenerationCannotOverwriteNewDraftSettings() throws Exception {
  var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup(); var draft = fixture.resolved();
  var tag = draftTag(draft); var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
  when(fixture.reader.currentRevision()).thenAnswer(invocation -> { entered.countDown(); assertThat(release.await(5, TimeUnit.SECONDS)).isTrue(); return 12L; });
  try (var executor = Executors.newSingleThreadExecutor()) {
   var pending = executor.submit(() -> fixture.service.generate(ACTOR, draft.id(), tag));
   assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
   var replacement = fixture.drafts.updateResolutions(ACTOR, draft.id(), tag, OrganisationExistingEmailStrategy.SKIP, java.util.List.of()).draft();
   release.countDown();
   assertThatThrownBy(() -> pending.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(com.jm.simpleorgchart.importworkflow.ImportProtocolException.class);
   assertThat(fixture.session.current(ACTOR)).contains(replacement);
  } finally { release.countDown(); }
 }
 @Test void staleAndRegenerationAuditContainsOnlyClosedOutcomesAndCounts() {
  var logger = (Logger) LoggerFactory.getLogger(OrganisationDataAudit.class); var appender = new ListAppender<ILoggingEvent>(); appender.start(); logger.addAppender(appender);
  try {
   var fixture = new OrganisationImportPreviewServiceTests(); fixture.setup(); var preview = fixture.generate(fixture.resolved());
   when(fixture.reader.currentRevision()).thenReturn(13L); when(fixture.reader.read()).thenReturn(snapshot(13, "#000000"));
   fixture.service.get(ACTOR, preview.id()); fixture.service.revalidate(ACTOR, preview.id(), fixture.previewTag(preview));
   var messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
   assertThat(messages).anyMatch(value -> value.contains("operation=organisation_import_stale") && value.contains("outcome=completed"));
   assertThat(messages).anyMatch(value -> value.contains("operation=organisation_import_revalidation") && value.contains("kind=DRAFT") && value.contains("decisionsRemoved=1"));
   assertThat(String.join(" ", messages)).doesNotContain("Engineering", "#000000", "#4f46e5", "admin@example.com", preview.id().toString());
  } finally { logger.detachAppender(appender); appender.stop(); }
 }
}

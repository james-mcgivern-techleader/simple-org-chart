package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.*;
import static com.codeborne.selenide.Selenide.*;
import static com.codeborne.selenide.Selectors.byRole;
import static org.assertj.core.api.Assertions.assertThat;

/** Accessible controls only; workflow fixtures use the same authenticated public APIs as the UI. */
public final class HistoryPage {
    public HistoryPage awaitLoaded() {
        $(byRole("heading","Organisation history")).shouldBe(visible);
        $(byRole("table","Organisation change history")).shouldBe(visible);
        return this;
    }
    public HistoryPage refresh() { $(byRole("button","Refresh history")).shouldBe(enabled).click(); return awaitLoaded(); }
    public HistoryPage expand(long revision) {
        $(byRole("button","Show details for revision "+revision)).shouldBe(visible).click();
        $(byRole("button","Hide details for revision "+revision)).shouldHave(attribute("aria-expanded","true"));
        return this;
    }
    public HistoryPage apply(String operation,long oldestSelected,int count) {
        $(byRole("radio",operation.equals("undo")?"Undo":"Redo")).shouldBe(enabled).click();
        $(byRole("checkbox","Select revision "+oldestSelected)).shouldBe(enabled).click();
        $(byRole("button","Review "+operation+" ("+count+")")).shouldBe(enabled).click();
        $(byRole("dialog","Review "+operation+" range")).shouldHave(text("earlier successes remain committed"));
        $(byRole("button","Confirm "+operation)).shouldBe(enabled).click();
        return this;
    }
    public HistoryPage result(int completed,int failed,int unstarted) {
        $$("[role='status']").findBy(text(completed+" completed, "+failed+" failed, "+unstarted+" unstarted.")).shouldBe(visible);
        return this;
    }
    public String receiptId() {
        var matcher=java.util.regex.Pattern.compile("Receipt ([0-9a-f-]{36})").matcher($("body").text());
        assertThat(matcher.find()).isTrue();return matcher.group(1);
    }
    public HistoryPage compare() {
        $(byRole("tab","Compare")).click();
        $("section[aria-label='Previous boundary']").shouldHave(text("Requested:"),text("Resolved revision 0"));
        $("section[aria-label='New boundary']").shouldHave(text("Requested:"),text("Resolved revision"));
        $(byRole("region","Previous organisation")).shouldBe(visible);
        $(byRole("region","New organisation")).shouldBe(visible);
        return this;
    }
}

package com.jm.simpleorgchart.ui;

import static com.codeborne.selenide.Condition.*;
import static com.codeborne.selenide.Selenide.*;
import static com.codeborne.selenide.Selectors.byRole;
import static org.assertj.core.api.Assertions.assertThat;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import com.codeborne.selenide.WebDriverRunner;
import com.jm.simpleorgchart.ui.pages.*;

class OrganisationHistoryUiJourneyIT {
    @RegisterExtension static final UiJourneyEnvironment environment=new UiJourneyEnvironment();

    @Test void administratorHistoryAndEmployeeDenial() throws Exception {
        var login=new LoginPage();login.loginAs("Ada Admin").complete("Engineering Lead","Platform");
        assertThat((Boolean)executeJavaScript("return window.isSecureContext && typeof crypto.randomUUID === 'function'"))
                .as("Browser journey must provide the secure context used by localhost/HTTPS deployments").isTrue();
        var history=new Navigation().openHistory();history.expand(0);
        $("body").shouldHave(text("Version 0"));
        team("Oldest");String blocked=team("Blocked");team("Newest");history.refresh();
        history.expand(3);$("body").shouldHave(text("Previous:"),text("New: Newest"));
        // A test-only constraint makes the middle item fail after the first independently commits.
        environment.executeDatabase("CREATE FUNCTION reject_history_journey() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF OLD.id='"+java.util.UUID.fromString(blocked)+"'::uuid THEN RAISE EXCEPTION 'journey safety constraint'; END IF; RETURN OLD; END; $$; CREATE TRIGGER reject_history_journey BEFORE DELETE ON team FOR EACH ROW EXECUTE FUNCTION reject_history_journey()");
        String receipt;
        try {history.apply("undo",1,3).result(1,1,1);receipt=history.receiptId();}
        finally {environment.executeDatabase("DROP TRIGGER reject_history_journey ON team; DROP FUNCTION reject_history_journey()");}
        var durable=request("GET","/api/history/ranges/"+receipt,null);
        assertThat(durable.get("status")).isEqualTo("FAILED");
        assertThat(((Number)durable.get("completedCount")).intValue()).isEqualTo(1);
        history.apply("redo",3,1).result(1,0,0);
        history.apply("undo",2,2).result(2,0,0);
        $("body").shouldHave(text("at revision 6"),text("at revision 7"));
        history.apply("redo",3,2).result(2,0,0);
        history.apply("undo",3,1).result(1,0,0);
        team("New branch");history.refresh();
        $(byRole("radio","Redo")).shouldBe(disabled);
        $("body").shouldHave(text("No longer redoable"));
        long beforeImport=((Number)request("GET","/api/history/head",null).get("revision")).longValue();
        importOrganisation();history.refresh();history.expand(beforeImport+1);
        $("body").shouldHave(text("Organisation JSON import"),text("Pre-import snapshot: revision "+beforeImport));
        history.compare();
        $(byRole("region","Previous organisation")).shouldHave(text("1 positions"));
        $(byRole("region","New organisation")).shouldHave(text("2 positions"),text("Vacant"));
        $(byRole("heading","Other changes")).shouldBe(visible);
        $("body").shouldHave(text("Imported history team"));
        $$("[role='img']").findBy(attributeMatching("aria-label","Historical organisation chart.*")).shouldBe(visible).sendKeys(Keys.ARROW_RIGHT,"0");
        capture("history-comparison-desktop");
        WebDriverRunner.getWebDriver().manage().window().setSize(new Dimension(390,844));
        $(byRole("region","New organisation")).shouldBe(visible);
        assertThat((Boolean)executeJavaScript("return document.documentElement.scrollWidth <= window.innerWidth + 1")).isTrue();
        capture("history-comparison-mobile");
        WebDriverRunner.getWebDriver().manage().window().setSize(new Dimension(1440,1000));
        login.logout();login.loginAs("Uma User");new ProfilePage().completeFirstLogin("Uma User","Engineering Lead");
        $(byRole("link","History")).shouldNot(exist);open("/history");
        $(byRole("heading","Access denied")).shouldBe(visible);
        assertThat(requestStatus("/api/history")).isEqualTo(403L);
    }

    private static String team(String name) {return (String)request("POST","/api/teams",Map.of("name",name,"colour","#123456")).get("id");}
    private static void capture(String name) throws java.io.IOException {
        java.nio.file.Files.write(java.nio.file.Path.of("target/ui-journey-artifacts",name+".png"),
                ((org.openqa.selenium.TakesScreenshot)WebDriverRunner.getWebDriver()).getScreenshotAs(org.openqa.selenium.OutputType.BYTES));
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> request(String method,String path,Object body) {
        Object value=((JavascriptExecutor)WebDriverRunner.getWebDriver()).executeAsyncScript("""
            const [method,path,body,done]=arguments;
            (async()=>{ const csrf=await (await fetch('/api/csrf')).json();
              const response=await fetch(path,{method,headers:{'Content-Type':'application/json',[csrf.headerName]:csrf.token},...(body===null?{}:{body:JSON.stringify(body)})});
              if(!response.ok)throw new Error('HTTP '+response.status);
              if(path.startsWith('/api/history')&&!response.headers.get('Cache-Control')?.includes('no-store'))throw new Error('History must be no-store');
              done(await response.json());
            })().catch(error=>done({error:String(error)}));
            """,method,path,body);
        var result=(Map<String,Object>)value;assertThat(result).doesNotContainKey("error");return result;
    }
    private static Long requestStatus(String path) {
        return (Long)((JavascriptExecutor)WebDriverRunner.getWebDriver()).executeAsyncScript("const [path,done]=arguments;fetch(path).then(r=>done(r.status));",path);
    }
    private static void importOrganisation() {
        Object result=((JavascriptExecutor)WebDriverRunner.getWebDriver()).executeAsyncScript("""
            const done=arguments[0];
            (async()=>{
              const csrf=await (await fetch('/api/csrf')).json();
              async function send(path,headers={},body){const r=await fetch(path,{method:'POST',headers:{[csrf.headerName]:csrf.token,...headers},body});const data=await r.json();if(!r.ok)throw new Error(JSON.stringify(data));return {data,etag:r.headers.get('ETag')};}
              const form=new FormData();form.append('settings',new Blob([JSON.stringify({existingEmailStrategy:'SKIP'})],{type:'application/json'}));
              const document={orgVersion:1,teams:[{name:'Imported history team',colour:'#abcdef'}],jobRoles:[],positions:[{id:crypto.randomUUID(),jobRole:'Engineering Lead',team:'Imported history team',managerPositionId:null,occupantEmail:null}],people:[]};
              form.append('file',new Blob([JSON.stringify(document)],{type:'application/json'}),'history.json');
              const draft=await send('/api/imports/organisation/drafts',{},form);
              const preview=await send('/api/imports/organisation/drafts/'+draft.data.draft.id+'/previews',{'If-Match':draft.etag});
              await send('/api/imports/organisation/previews/'+preview.data.preview.id+'/confirmations',{'If-Match':preview.etag,'Idempotency-Key':crypto.randomUUID()});done('ok');
            })().catch(error=>done(String(error)));
            """);
        assertThat(result).isEqualTo("ok");
    }
}

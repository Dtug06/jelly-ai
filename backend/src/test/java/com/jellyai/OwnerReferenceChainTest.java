package com.jellyai;

import com.jellyai.account.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class OwnerReferenceChainTest {
    @TempDir Path dir;
    final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    final JsonMapper json=JsonMapper.builder().build();
    String base,csrf;
    JsonNode call(String method,String path,Object body,int expected)throws Exception{
        var req=HttpRequest.newBuilder(URI.create(base+path)).timeout(java.time.Duration.ofSeconds(15));
        if(csrf!=null)req.header("X-CSRF-TOKEN",csrf);
        if(body!=null)req.header("Content-Type","application/json").method(method,
            HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        var r=http.send(req.build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(expected,r.statusCode(),method+" "+path);
        if(expected==204)return null;
        if(path.startsWith("/memories")||path.startsWith("/privacy")||path.endsWith("/memory-source"))
            assertTrue(r.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        return r.body().isBlank()?null:json.readTree(r.body());
    }
    JsonNode get(String path)throws Exception{return call("GET",path,null,200);}
    JsonNode post(String path,Object body)throws Exception{return call("POST",path,body,200);}
    String send(String text)throws Exception{
        var receipt=call("POST","/chat/turns",Map.of("clientMessageId",UUID.randomUUID(),"text",text),201);
        for(int n=0;n<150;n++){
            var attempt=get("/chat/attempts/"+receipt.get("attemptId").asString());
            if("COMPLETED".equals(attempt.get("status").asString()))return attempt.get("message").get("text").asString();
            Thread.sleep(100);
        }
        throw new AssertionError("attempt did not complete");
    }
    void action(String op,String block)throws Exception{
        var preview=post("/privacy/preview",Map.of("operation",op,"scope",Map.of("blockId",block,"expectedVersion",1)));
        var result=post("/privacy/apply",Map.of("requestId",UUID.randomUUID(),"previewId",preview.get("previewId").asString()));
        assertEquals("EFFECTIVE",result.get("status").asString());
    }
    @Test void allowThenWithdraw() throws Exception {
        assertEquals(0,new ProcessBuilder("node","src/test/s1-03-fixture-check.mjs").inheritIO().start().waitFor());
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(System.getenv("JELLY_TEST_DB_URL"),
            System.getenv("JELLY_TEST_DB_USER"),System.getenv("JELLY_TEST_DB_PASSWORD"));
        org.flywaydb.core.Flyway.configure().dataSource(ds).load().migrate();
        var log=dir.resolve("journal");var witness=dir.resolve("watermark");
        new PrivacyRecovery(ds,new OwnerFence(),log,witness,p->{}).initialize();
        try(var app=new org.springframework.boot.builder.SpringApplicationBuilder(JellyAiApplication.class)
            .profiles("local","synthetic-memory").properties(Map.of("DB_URL",ds.getUrl(),"DB_USER",ds.getUsername(),
                "DB_PASSWORD",ds.getPassword(),"server.port","0","jelly.privacy.journal",log.toString(),
                "jelly.privacy.watermark",witness.toString(),"jelly.mock.scenario","recall-proof","jelly.mock.delay-ms","0")).run()){
            base="http://127.0.0.1:"+app.getEnvironment().getProperty("local.server.port")+"/api/v1";
            String password="synthetic-"+UUID.randomUUID();
            app.getBean(OwnerProvisioning.class).provision("synthetic-owner","Synthetic owner",password);
            csrf=get("/csrf").get("token").asString();
            call("POST","/auth/login",Map.of("username","synthetic-owner","password",password),204);
            csrf=get("/csrf").get("token").asString();
            send(PolicyConsentTest.A);
            var history=get("/chat/messages");
            var user=history.get("items").valueStream().filter(m->"USER".equals(m.get("role").asString())).findFirst().orElseThrow();
            var source=get("/chat/messages/"+user.get("id").asString()+"/memory-source");
            String ref=source.get("sourceRef").asString();
            post("/privacy/consents",Map.of("requestId",UUID.randomUUID(),"sourceRef",ref,"purpose","DURABLE_MEMORY",
                "decision","GRANT","expectedVersion",0));
            var flags=get("/settings/memory");
            call("PATCH","/settings/memory",Map.of("requestId",UUID.randomUUID(),"expectedVersion",flags.get("version"),
                "autoEnabled",false,"recallEnabled",true),200);
            var job=call("POST","/memories/remember",Map.of("requestId",UUID.randomUUID(),"input",Map.of("kind","RECENT_SOURCE",
                "sourceRef",ref,"expectedRevision",source.get("revision"))),202);
            String block=null;
            for(int n=0;n<450;n++){
                var ids=get("/memory-jobs/"+job.get("jobId").asString()).get("blockIds");
                if(!ids.isEmpty()){block=ids.get(0).asString();break;}
                Thread.sleep(100);
            }
            assertNotNull(block);
            assertEquals("Mock recall: NONE.",send(PolicyConsentTest.QUERY));
            var settled=get("/chat/messages/"+user.get("id").asString()+"/memory-source");
            var docs=get("/memories").get("items");
            assertEquals(1,docs.size());
            String doc=docs.get(0).get("id").asString();
            var detail=get("/memories/"+doc);
            assertEquals(block,detail.get("blocks").get(0).get("id").asString());
            assertFalse(detail.toString().contains(PolicyConsentTest.A));
            call("GET","/memories/"+UUID.randomUUID(),null,404);
            call("POST","/privacy/preview",Map.of("operation","ALLOW","scope",Map.of("blockId",block,"expectedVersion",2)),409);
            call("POST","/privacy/consents",Map.of("requestId",UUID.randomUUID(),"sourceRef",ref,"purpose","DERIVED_RECALL",
                "decision","GRANT","expectedVersion",1),400);
            call("POST","/memories/remember",Map.of("requestId",UUID.randomUUID(),"input",Map.of("kind","NEW_TEXT","text",PolicyConsentTest.A)),409);
            var stale=post("/privacy/preview",Map.of("operation","ALLOW","scope",Map.of("blockId",block,"expectedVersion",1)));
            action("ALLOW",block);
            assertTrue(send(PolicyConsentTest.QUERY).contains("DERIVED_RECALL"));
            action("WITHDRAW",block);
            assertEquals("Mock recall: NONE.",send(PolicyConsentTest.QUERY));
            var change=Map.of("requestId",UUID.randomUUID(),"expectedVersion",1,"pinned",true,"priority","CORE");
            call("PATCH","/memory-blocks/"+block,change,200);
            call("PATCH","/memory-blocks/"+block,change,200);
            var updated=get("/memories/"+doc).get("blocks").get(0);
            assertTrue(updated.get("pinned").asBoolean());
            assertEquals("CORE",updated.get("priority").asString());
            call("PATCH","/memory-blocks/"+block,Map.of("requestId",UUID.randomUUID(),"expectedVersion",1,"text",DerivedSupportTest.RAW),409);
            call("PATCH","/memory-blocks/"+block,Map.of("requestId",UUID.randomUUID(),"expectedVersion",2,"text",DerivedSupportTest.RAW),200);
            assertEquals(DerivedSupportTest.RAW,get("/memories/"+doc).get("blocks").get(0).get("text").asString());
            var newJob=call("POST","/memories/remember",Map.of("requestId",UUID.randomUUID(),"input",Map.of("kind","NEW_TEXT","text",DerivedSupportTest.SWITCH)),202);
            post("/memory-jobs/"+newJob.get("jobId").asString()+"/cancel",Map.of());
            assertEquals("CANCELLED",get("/memory-jobs/"+newJob.get("jobId").asString()).get("reason").asString());
            send(PolicyConsentTest.A);
            var second=get("/chat/messages").get("items").valueStream().filter(m->"USER".equals(m.get("role").asString()))
                .reduce((a,b)->b).orElseThrow();
            String link="/chat/messages/"+second.get("id").asString()+"/memory-source";
            var candidate=get(link);
            assertNotEquals(ref,candidate.get("sourceRef").asString());
            var owned=post("/privacy/preview",Map.of("operation","FORGET","scope",Map.of("sourceRef",candidate.get("sourceRef"),"expectedVersion",candidate.get("revision"))));
            var audit=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
            java.util.function.Supplier<String> state=()->audit.sql("""
                SELECT jsonb_build_array((SELECT sum(epoch) FROM settings),(SELECT count(*) FROM privacy_receipt),
                    (SELECT count(*) FROM block_allow_receipt),(SELECT sum(version) FROM memory_block))::text
                """).query(String.class).single();
            assertAll(
                ()->assertFalse(settled.get("allowedActions").toString().contains("REMEMBER")),
                ()->{
                    var before=state.get();
                    call("POST","/privacy/apply",Map.of("requestId",UUID.randomUUID(),"previewId",stale.get("previewId")),409);
                    assertEquals(before,state.get());
                },
                ()->{
                    var changeDoc=Map.of("requestId",UUID.randomUUID(),"title","Learning","aliases",List.of("Guides"),
                        "expectedVersion",get("/memories/"+doc).get("version"));
                    call("PATCH","/memories/"+doc,changeDoc,200);
                    call("PATCH","/memories/"+doc,changeDoc,200);
                    var renamed=get("/memories/"+doc);
                    assertEquals("Learning",renamed.get("title").asString());
                    assertEquals("Guides",renamed.get("aliases").get(0).asString());
                    call("PATCH","/memories/"+doc,Map.of("requestId",UUID.randomUUID(),"title",PolicyConsentTest.A,
                        "aliases",List.of(),"expectedVersion",renamed.get("version")),400);
                },
                ()->{
                    var p=post("/privacy/preview",Map.of("operation","DENY","scope",Map.of("sourceRef",candidate.get("sourceRef"),
                        "expectedVersion",candidate.get("revision"))));
                    var payload=Map.of("requestId",UUID.randomUUID(),"previewId",p.get("previewId"));
                    var r=post("/privacy/apply",payload);
                    assertEquals("EFFECTIVE",r.get("status").asString());
                    assertEquals(r,post("/privacy/apply",payload));
                    assertEquals("DENIED",get(link).get("consent").asString());
                },
                ()->{
                    var db=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
                    var other=new Accounts(db).createOwner("second-owner","Second",password);
                    new com.jellyai.conversation.Timelines(db).createFor(other);
                    call("POST","/auth/logout",Map.of(),204);
                    csrf=get("/csrf").get("token").asString();
                    call("POST","/auth/login",Map.of("username","second-owner","password",password),204);
                    csrf=get("/csrf").get("token").asString();
                    var before=state.get();
                    var otherPreview=call("POST","/privacy/apply",Map.of("requestId",UUID.randomUUID(),"previewId",owned.get("previewId")),404);
                    var absent=call("POST","/privacy/apply",Map.of("requestId",UUID.randomUUID(),"previewId",UUID.randomUUID()),404);
                    for(var error:List.of(absent,otherPreview)){
                        assertEquals(4,error.size());
                        UUID.fromString(error.get("requestId").asString());
                        assertEquals("NOT_FOUND",error.get("code").asString());
                        assertEquals("Resource not found",error.get("message").asString());
                        assertFalse(error.get("retryable").asBoolean());
                    }
                    assertFalse(otherPreview.toString().contains(ref));
                    assertEquals(before,state.get());
                    call("GET",link,null,404);
                    call("GET","/memories/"+doc,null,404);
                    call("POST","/privacy/preview",Map.of("operation","FORGET","scope",Map.of("sourceRef",ref,"expectedVersion",1)),404);
                });
        }
    }
}

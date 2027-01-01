package com.jellyai.account;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import com.jellyai.context.RecallCatalog;
import com.jellyai.conversation.ConversationFault;
import com.jellyai.evidence.RecallGrants;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("synthetic-memory")
@ConditionalOnProperty(name={"jelly.privacy.journal","jelly.privacy.watermark"})
@RequestMapping("/api/v1")
final class OwnerMemoryApi {
    private final JdbcClient db;
    private final OwnerFence fence;
    private final PlatformTransactionManager manager;
    private final Clock clock;
    OwnerMemoryApi(JdbcClient db,OwnerFence fence,PlatformTransactionManager manager,Clock clock){
        this.db=db;this.fence=fence;this.manager=manager;this.clock=clock;
    }

    private static ConversationFault missing(){return new ConversationFault(404,"NOT_FOUND");}
    private static ConversationFault conflict(){return new ConversationFault(409,"INVALID_STATE");}
    private static void valid(boolean condition){if(!condition)throw new IllegalArgumentException();}
    private static UUID id(Object value){
        valid(value instanceof String);
        UUID id=UUID.fromString((String)value);
        valid(id.toString().equalsIgnoreCase((String)value));
        return id;
    }
    private static long number(Object value){
        valid(value instanceof Integer||value instanceof Long);
        long n=((Number)value).longValue(); valid(n>=0);return n;
    }
    private static Map<?,?> fields(Object value,String... keys){
        valid(value instanceof Map<?,?> map&&map.keySet().equals(Set.of(keys)));
        return (Map<?,?>)value;
    }
    private UUID owner(Authentication auth){
        if(fence.recovery()==null)throw missing();
        return (UUID)auth.getPrincipal();
    }
    private PolicyActions actions(UUID owner){return new PolicyActions(db,manager,fence,clock,owner);}
    private ResponseEntity<?> reply(int status,Supplier<?> work){
        try{
            Object body=work.get();
            if(body instanceof Map<?,?> m&&"PENDING".equals(m.get("status"))&&status==200&&m.containsKey("statusUrl"))status=202;
            return ResponseEntity.status(status).header("Cache-Control","no-store").body(body);
        }
        catch(NoSuchElementException|org.springframework.dao.EmptyResultDataAccessException e){throw missing();}
        catch(IllegalStateException e){
            if("INACCESSIBLE".equals(e.getMessage()))throw missing();
            if("MANIFEST_PENDING".equals(e.getMessage())||"FRESHNESS_UNVERIFIED".equals(e.getMessage()))
                throw new ConversationFault(503,"OWNER_STATE_INVALID");
            throw conflict();
        }
    }

    private record Source(UUID ref,long revision,Instant at,String state,String fixture,String consent,long consentVersion,
                          boolean excluded,UUID message,long messageRevision,long sequence){}
    private Source source(UUID owner,UUID handle,boolean byMessage){
        return db.sql("""
            SELECT e.id,e.eligibility_revision,e.observed_at,e.state,a.fixture_id,
                   coalesce(c.decision,'ABSENT'),coalesce(c.revision,0),e.synthesis_excluded,
                   e.message_id,m.content_revision,e.source_seq
            FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
            LEFT JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id
            LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
            WHERE e.owner=? AND e.metadata_visible AND e.state<>'PURGED' AND
            """+(byMessage?"e.message_id=?":"e.id=?")).params(owner,handle)
            .query((r,n)->new Source(r.getObject(1,UUID.class),r.getLong(2),r.getTimestamp(3).toInstant(),r.getString(4),
                r.getString(5),r.getString(6),r.getLong(7),r.getBoolean(8),r.getObject(9,UUID.class),r.getLong(10),r.getLong(11)))
            .optional().orElseThrow(OwnerMemoryApi::missing);
    }

    // Exact finite verification on a current owner-visible USER source. No grant is issued here.
    private String classify(UUID owner,Source s){
        if(s.fixture!=null)return s.fixture;
        if(!"ACTIVE".equals(s.state)||!RecallGrants.recent(s.at,clock.instant()))return "";
        String text=db.sql("SELECT content FROM message WHERE owner=? AND id=? AND role='USER' AND content_revision=?")
            .params(owner,s.message,s.messageRevision).query(String.class).optional().orElse("");
        for(String name:List.of("S201-A","S201-B","preference"))
            if(RecallCatalog.fixture(name).orElseThrow().input().equals(text))return name;
        return "";
    }

    private void attest(UUID owner,UUID ref,long expected,boolean sensitive){
        fence.withOwner(owner,()->new TransactionTemplate(manager).execute(status->{
            var policy=new OwnerPolicies(db).lock(owner).orElseThrow();
            var s=source(owner,ref,false);
            if(s.fixture!=null)return true;
            if(s.revision!=expected||!s.state.equals("ACTIVE"))throw conflict();
            var name=classify(owner,s);
            if(name.isEmpty()||RecallCatalog.sensitive(name)!=sensitive||!RecallGrants.recent(s.at,clock.instant()))throw conflict();
            db.sql("""
                INSERT INTO recall_attestation(owner,source_id,message_id,source_seq,observed_at,message_revision,
                    fixture_id,catalog_version,content_digest,verified_at,verification_epoch,provenance,eligibility_at_verification)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,'EXACT_AUTHORIZED_USER_UTF8',?)
                """).params(owner,ref,s.message,s.sequence,Timestamp.from(s.at),s.messageRevision,name,
                    sensitive?RecallCatalog.POLICY_VERSION:RecallCatalog.VERSION,
                    RecallCatalog.digest(RecallCatalog.fixture(name).orElseThrow().input()),Timestamp.from(clock.instant()),
                    policy.epoch(),s.revision).update();
            return true;
        }));
    }

    @GetMapping("/chat/messages/{message}/memory-source")
    ResponseEntity<?> reference(Authentication auth,@PathVariable String message){
        UUID owner=owner(auth);
        return reply(200,()->fence.withOwner(owner,()->{
            var s=source(owner,id(message),true);
            var allowed=new ArrayList<String>();
            if(s.state.equals("ACTIVE")){
                var name=classify(owner,s);
                if(RecallCatalog.sensitive(name))allowed.add(s.consent.equals("GRANTED")?"REVOKE":"GRANT");
                if(RecallCatalog.sensitive(name)&&Set.of("ABSENT","REVOKED").contains(s.consent))allowed.add("DENY");
                if(!actions(owner).selectionBlocked(s.ref)&&!s.excluded&&RecallGrants.recent(s.at,clock.instant())&&
                    (name.equals("preference")||name.equals("S201-A")&&s.consent.equals("GRANTED")))allowed.add("REMEMBER");
                allowed.add("FORGET");
            }
            allowed.add("DELETE_HISTORY");
            return Map.of("sourceRef",s.ref,"revision",s.revision,"consent",s.consent,"consentVersion",s.consentVersion,
                "label","User message · "+s.at.atZone(ZoneOffset.UTC).toLocalDate(),"allowedActions",allowed);
        }));
    }

    @GetMapping("/settings")
    ResponseEntity<?> profile(Authentication auth){
        var owner=owner(auth);
        return reply(200,()->fence.withOwner(owner,()->AccountSettings.read(db,owner)));
    }

    @PatchMapping(value="/settings",consumes="application/json")
    ResponseEntity<?> updateProfile(Authentication auth,@RequestBody byte[] body){
        var owner=owner(auth);
        var patch=AccountSettings.parse(body);
        try {
            return ResponseEntity.ok().header("Cache-Control","no-store")
                .body(fence.recovery().profile(owner,patch,clock));
        } catch(IllegalStateException ex) {
            if("IDEMPOTENCY_CONFLICT".equals(ex.getMessage()))throw new ConversationFault(409,ex.getMessage());
            throw new ConversationFault(503,"OWNER_STATE_INVALID");
        }
    }

    @PatchMapping("/settings/memory")
    ResponseEntity<?> settings(Authentication auth,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);
        fields(body,"requestId","expectedVersion","autoEnabled","recallEnabled");
        valid(body.get("autoEnabled") instanceof Boolean&&body.get("recallEnabled") instanceof Boolean);
        return reply(200,()->actions(owner).settings(id(body.get("requestId")),number(body.get("expectedVersion")),
            (boolean)body.get("autoEnabled"),(boolean)body.get("recallEnabled")).orElseThrow());
    }

    @PostMapping("/privacy/consents")
    ResponseEntity<?> consent(Authentication auth,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);
        fields(body,"requestId","sourceRef","purpose","decision","expectedVersion");
        valid("DURABLE_MEMORY".equals(body.get("purpose"))&&"GRANT".equals(body.get("decision")));
        UUID ref=id(body.get("sourceRef")),request=id(body.get("requestId"));
        long version=number(body.get("expectedVersion"));
        return reply(200,()->{
            var s=fence.withOwner(owner,()->source(owner,ref,false));
            if(s.fixture==null&&version!=s.consentVersion)throw conflict();
            attest(owner,ref,s.revision,true);
            var r=actions(owner).apply(request,PolicyActions.Action.GRANT,null,new PolicyActions.Target(ref,version,0));
            return Map.of("requestId",request,"changed",r.changed());
        });
    }

    @PostMapping("/memories/remember")
    ResponseEntity<?> remember(Authentication auth,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);
        fields(body,"requestId","input");
        UUID key=id(body.get("requestId"));
        return reply(202,()->{
            var input=body.get("input");
            PolicyActions.Pending job;
            if(input instanceof Map<?,?> map&&"NEW_TEXT".equals(map.get("kind"))){
                fields(input,"kind","text");
                valid(map.get("text") instanceof String);
                job=actions(owner).remember(key,(String)map.get("text")).orElseThrow(OwnerMemoryApi::conflict);
            }else{
                var map=fields(input,"kind","sourceRef","expectedRevision");
                valid("RECENT_SOURCE".equals(map.get("kind")));
                UUID ref=id(map.get("sourceRef"));long revision=number(map.get("expectedRevision"));
                attest(owner,ref,revision,false);
                job=actions(owner).select(key,ref,revision).orElseThrow(OwnerMemoryApi::conflict);
            }
            return Map.of("jobId",job.job(),"state","PENDING","statusUrl","/api/v1/memory-jobs/"+job.job());
        });
    }

    private static final String VISIBLE="""
        FROM memory_block b JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
        WHERE b.owner=? AND b.state='ACTIVE' AND NOT b.archived AND NOT d.archived
          AND b.support_count=(SELECT count(*) FROM memory_support s
              JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id
              LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
              WHERE s.owner=b.owner AND s.block_id=b.id AND e.state='ACTIVE' AND e.metadata_visible
              AND s.message_id IS NOT DISTINCT FROM e.message_id
              AND (m.content_revision=s.message_revision OR (e.kind IN ('USER_EXPLICIT_TEXT','USER_EDIT_TEXT') AND e.text IS NOT NULL))
              AND e.eligibility_revision=s.eligibility_revision)
        """;

    @GetMapping("/memories")
    ResponseEntity<?> documents(Authentication auth,@RequestParam(defaultValue="") String query,
            @RequestParam(required=false) String cursor,@RequestParam(defaultValue="false") boolean core){
        UUID owner=owner(auth);
        valid(query.length()<=120);
        return reply(200,()->fence.withOwner(owner,()->{
            var rows=db.sql("SELECT DISTINCT d.id,d.version,d.title "+VISIBLE+"""
                AND d.id>? AND (NOT ? OR b.priority='CORE')
                AND (position(lower(?) in lower(d.title))>0 OR position(lower(?) in lower(b.text))>0)
                ORDER BY d.id LIMIT 21
                """).params(owner,cursor==null?new UUID(0,0):id(cursor),core,query,query)
                .query((r,n)->Map.of("id",r.getObject(1,UUID.class),"version",r.getLong(2),"title",r.getString(3))).list();
            return Map.of("items",rows.stream().limit(20).toList(),"nextCursor",rows.size()>20?rows.get(19).get("id"):"");
        }));
    }

    @GetMapping("/memories/{document}")
    ResponseEntity<?> detail(Authentication auth,@PathVariable String document,
             @RequestParam(required=false) String cursor){
        UUID owner=owner(auth),doc=id(document);
        return reply(200,()->fence.withOwner(owner,()->{
            var blocks=db.sql("""
                SELECT b.id,b.version,b.text,b.priority,b.pinned,b.epistemic,
                    EXISTS(SELECT 1 FROM block_recall p WHERE p.owner=b.owner AND p.block_id=b.id
                        AND p.enabled AND p.version=b.version) AS permitted,
                    (SELECT count(*) FROM eligible_block_root v WHERE v.owner=b.owner AND v.block_id=b.id
                        AND NOT EXISTS (SELECT 1 FROM memory_order_change c WHERE c.owner=v.owner AND
                          (c.earlier_source=v.source_id OR c.earlier=v.block_id OR (c.protected_conflict AND c.later=v.block_id))))
                        = b.support_count AS eligible
                """+VISIBLE+" AND d.id=? AND b.id>? ORDER BY b.id LIMIT 21")
                .params(owner,doc,cursor==null?new UUID(0,0):id(cursor)).query((r,n)->{
                    var block=r.getObject(1,UUID.class);
                    var refs=db.sql("""
                        SELECT e.id,e.eligibility_revision,e.kind FROM memory_support s
                        JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id
                        WHERE s.owner=? AND s.block_id=? ORDER BY e.id
                        """).params(owner,block).query((row,i)->Map.of("sourceRef",row.getObject(1,UUID.class),
                            "revision",row.getLong(2),"label",row.getString(3).equals("CHAT_USER_MESSAGE")?"User message":"Owner text")).list();
                    return Map.of("id",block,"version",r.getLong(2),"text",r.getString(3),"priority",r.getString(4),
                        "pinned",r.getBoolean(5),"epistemic",r.getString(6),"allowed",r.getBoolean(7)&&r.getBoolean(8),
                        "eligible",r.getBoolean(8),"sourceRefs",refs);
                }).list();
            if(blocks.isEmpty())throw missing();
            return db.sql("SELECT title,version,aliases::text FROM memory_document WHERE owner=? AND id=? AND NOT archived")
                .params(owner,doc).query((r,n)->Map.of("id",doc,"title",r.getString(1),"version",r.getLong(2),
                    "aliases",tools.jackson.databind.json.JsonMapper.builder().build().readTree(r.getString(3)),
                    "blocks",blocks.stream().limit(20).toList(),"nextCursor",blocks.size()>20?blocks.get(19).get("id"):""))
                .optional().orElseThrow(OwnerMemoryApi::missing);
        }));
    }

    @PatchMapping("/memories/{document}")
    ResponseEntity<?> rename(Authentication auth,@PathVariable String document,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth),doc=id(document);
        fields(body,"requestId","expectedVersion","title","aliases");
        UUID request=id(body.get("requestId"));
        long version=number(body.get("expectedVersion"));
        var labels=Set.of("Memory","Learning","Guides","Examples");
        valid(body.get("title") instanceof String title&&labels.contains(title));
        valid(body.get("aliases") instanceof List<?> list&&list.stream().allMatch(a->a instanceof String&&labels.contains(a))
            &&list.stream().distinct().count()==list.size());
        String aliases=tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(body.get("aliases"));
        String digest=RecallCatalog.digest("rename/"+doc+"/"+version+"/"+body.get("title")+"/"+aliases);
        return reply(200,()->fence.withOwner(owner,()->new TransactionTemplate(manager).execute(status->{
            var policy=new OwnerPolicies(db).lock(owner).orElseThrow();
            if(!db.sql("SELECT EXISTS(SELECT 1 "+VISIBLE+" AND d.id=?)").params(owner,doc).query(Boolean.class).single())throw missing();
            var actions=actions(owner);
            if(actions.lookup(request,digest).isEmpty()){
                if(db.sql("""
                    UPDATE memory_document SET title=?,aliases=CAST(? AS jsonb),version=version+1
                    WHERE owner=? AND id=? AND version=? AND NOT archived
                    """).params(body.get("title"),aliases,owner,doc,version).update()!=1)throw conflict();
                actions.recordReceipt(request,digest,"RENAME",true,policy.epoch(),Map.of(doc.toString(),version+1));
            }
            return Map.of("requestId",request,"version",version+1);
        })));
    }

    @PatchMapping("/memory-blocks/{block}")
    ResponseEntity<?> update(Authentication auth,@PathVariable String block,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth),target=id(block),request=id(body.get("requestId"));
        long version=number(body.get("expectedVersion"));
        return reply(200,()->{
            var policy=actions(owner);
            PolicyActions.Receipt receipt;
            if(body.containsKey("text")){
                fields(body,"requestId","expectedVersion","text");
                valid(body.get("text") instanceof String);
                receipt=policy.edit(request,target,version,(String)body.get("text")).orElseThrow(OwnerMemoryApi::conflict);
            }else{
                fields(body,"requestId","expectedVersion","pinned","priority");
                valid(body.get("pinned") instanceof Boolean&&List.of("CORE","NORMAL").contains(body.get("priority")));
                receipt=policy.flags(request,target,version,(Boolean)body.get("pinned"),"CORE".equals(body.get("priority")))
                    .orElseThrow(OwnerMemoryApi::missing);
            }
            return Map.of("requestId",request,"operation",receipt.operation(),"changed",receipt.changed());
        });
    }

    @PostMapping("/memory-jobs/{job}/cancel")
    ResponseEntity<?> cancel(Authentication auth,@PathVariable String job,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);fields(body);
        return reply(200,()->{
            if(!actions(owner).cancel(id(job)))throw conflict();
            return Map.of("state","CANCELLED");
        });
    }

    @PostMapping("/privacy/preview")
    ResponseEntity<?> preview(Authentication auth,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);
        fields(body,"operation","scope");
        var op=PrivacyRecovery.Action.valueOf(String.valueOf(body.get("operation")));
        valid(op!=PrivacyRecovery.Action.SETTINGS);
        boolean block=Set.of(PrivacyRecovery.Action.ALLOW,PrivacyRecovery.Action.WITHDRAW,PrivacyRecovery.Action.REMOVE).contains(op);
        String key=block?"blockId":"sourceRef";
        var scope=fields(body.get("scope"),key,"expectedVersion");
        var target=id(scope.get(key));
        return reply(200,()->{
            fence.withOwner(owner,()->{
                if(block){
                    if(db.sql("SELECT count(*) FROM memory_block WHERE owner=? AND id=? AND state='ACTIVE' AND NOT archived")
                        .params(owner,target).query(Integer.class).single()!=1)throw missing();
                }else {
                    var s=source(owner,target,false);
                    if(op==PrivacyRecovery.Action.DENY&&!RecallCatalog.sensitive(classify(owner,s)))throw missing();
                }
                return true;
            });
            var p=fence.recovery().preview(owner,op,target,number(scope.get("expectedVersion")));
            return Map.of("previewId",p.id(),"expiresAt",p.expires(),"operation",op,
                "affectedCounts",Map.of("sources",p.roots().size(),"blocks",p.blocks().size(),"attempts",p.attempts().size()));
        });
    }

    private Map<String,Object> operation(PrivacyRecovery.Receipt receipt){
        return Map.of("requestId",receipt.request(),"status",receipt.status(),"purgeStatus",receipt.purge(),
            "statusUrl","/api/v1/privacy/operations/"+receipt.request());
    }
    @PostMapping("/privacy/apply")
    ResponseEntity<?> apply(Authentication auth,@RequestBody Map<String,Object> body){
        UUID owner=owner(auth);
        fields(body,"requestId","previewId");
        return reply(200,()->{
            var service=fence.recovery();
            var receipt=service.apply(owner,id(body.get("requestId")),id(body.get("previewId")));
            if(receipt.purge().equals("PENDING")){
                service.purge(owner,receipt.request());
                receipt=service.receipt(owner,receipt.request());
            }
            return operation(receipt);
        });
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=1000)
    void retryPendingPurge(){
        var recovery=fence.recovery();
        if(recovery!=null)recovery.retryDue();
    }

    @GetMapping("/privacy/operations/{request}")
    ResponseEntity<?> receipt(Authentication auth,@PathVariable String request){
        UUID owner=owner(auth);
        return reply(200,()->operation(fence.recovery().statusOnly(owner,id(request))));
    }
}

package com.jellyai.account;

import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import com.jellyai.context.RecallCatalog;
import org.springframework.jdbc.core.simple.JdbcClient;
import com.jellyai.conversation.ConversationFault;

record AccountSettings(long version,String timezone,String locale,String defaultArea,
                       boolean autoMemoryEnabled,boolean recallEnabled) {
    private static final JsonMapper JSON=JsonMapper.builder()
        .enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Set<String> ZONES=java.time.ZoneId.getAvailableZoneIds();
    record Result(UUID requestId,long version,boolean changed){}
    record Patch(UUID id,long expected,Map<String,Object> values,String digest){
        AccountSettings apply(AccountSettings old){
            return new AccountSettings(expected,
                (String)values.getOrDefault("timezone",old.timezone),
                (String)values.getOrDefault("locale",old.locale),
                (String)values.getOrDefault("defaultArea",old.defaultArea),
                (boolean)values.getOrDefault("autoMemoryEnabled",old.autoMemoryEnabled),
                (boolean)values.getOrDefault("recallEnabled",old.recallEnabled));
        }
    }
    static Patch parse(byte[] body){
        Map<String,Object> fields;
        try { fields=JSON.readValue(body,new tools.jackson.core.type.TypeReference<TreeMap<String,Object>>(){}); }
        catch(tools.jackson.core.JacksonException ex){throw new IllegalArgumentException();}
        if(fields==null || !(fields.remove("requestId") instanceof String key)
            || !(fields.remove("expectedVersion") instanceof Number n)
            || !(n instanceof Long || n instanceof Integer) || n.longValue()<1 || fields.isEmpty())
            throw new IllegalArgumentException();
        UUID id=UUID.fromString(key);
        if(!id.toString().equalsIgnoreCase(key))throw new IllegalArgumentException();
        for(var entry:fields.entrySet()){
            var v=entry.getValue();
            if(entry.getKey().equals("defaultArea") && v==null)continue;
            if(Set.of("autoMemoryEnabled","recallEnabled").contains(entry.getKey())){
                if(!(v instanceof Boolean))throw new IllegalArgumentException();
                continue;
            }
            if(!(v instanceof String s))throw new IllegalArgumentException();
            boolean valid=switch(entry.getKey()){
                case "locale" -> Set.of("en-US","vi-VN").contains(s);
                case "timezone" -> s.equals("UTC") || s.length()<=64 && s.contains("/") && ZONES.contains(s);
                case "defaultArea" -> Set.of("Da Nang","Hanoi").contains(s);
                default -> throw new IllegalArgumentException();
            };
            if(!valid)throw new ConversationFault(422,"INVALID_INPUT");
        }
        return new Patch(id,n.longValue(),Collections.unmodifiableMap(fields),
            RecallCatalog.digest("profile-v1/"+n.longValue()+"/"+JSON.writeValueAsString(fields)));
    }
    static Result result(UUID request,PolicyActions.Receipt receipt){
        if(receipt.operation().equals("RECOVERED_RESTRICTIVE_ONLY"))throw new ConversationFault(409,"RECONFIRM_REQUIRED");
        return new Result(request,JSON.readTree(receipt.versions()).get("settings").asLong(),receipt.changed());
    }
    PolicyActions.Receipt save(JdbcClient db,PolicyActions policy,UUID owner,UUID request,String digest,
                               long epoch,boolean changed,String outcome){
        if(changed && db.sql("""
            UPDATE settings SET timezone=?,locale=?,area_ref=?,auto_enabled=?,recall_enabled=?,version=version+1
            WHERE owner=? AND version=?
            """).params(timezone,locale,defaultArea,autoMemoryEnabled,recallEnabled,owner,version).update()!=1)
            throw new ConversationFault(409,"VERSION_CONFLICT");
        return policy.recordReceipt(request,digest,outcome,changed,epoch,Map.of("settings",changed?version+1:version));
    }
    static AccountSettings read(JdbcClient db,UUID owner) {
        return db.sql("""
            SELECT version,timezone,locale,area_ref,auto_enabled,recall_enabled FROM settings s
            WHERE s.owner=? AND EXISTS(SELECT 1 FROM account a WHERE a.id=s.owner AND a.status='ACTIVE')
            """).param(owner).query((r,n)->new AccountSettings(r.getLong(1),r.getString(2),r.getString(3),
                r.getString(4),r.getBoolean(5),r.getBoolean(6))).optional()
            .orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
    }
}

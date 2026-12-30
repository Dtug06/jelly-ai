package com.jellyai.conversation;

import com.jellyai.context.RecallCatalog;
import com.jellyai.context.SyntheticContext.Envelope;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Admission metadata only. Result bodies stay in the worker. */
final class RoundBindings {
    private static final JsonMapper JSON=new JsonMapper();
    private final JdbcClient db;
    RoundBindings(JdbcClient db){this.db=db;}

    private record Ref(int position,String id,String digest,String lineage){}

    boolean matchesRequest(UUID reservation,int ordinal,String lineage,Envelope envelope){
        var refs=db.sql("""
            SELECT position,call_id,result_digest,lineage_digest FROM offline_tool_result
            WHERE reservation_id=? AND ordinal<? ORDER BY position FOR SHARE
            """).params(reservation,ordinal).query((r,i)->new Ref(r.getInt(1),r.getString(2),
                r.getString(3),r.getString(4))).list();
        if(refs.isEmpty())return false;
        var items=JSON.readTree(envelope.serialized()).get("toolResults");
        if(items==null||!items.isArray()||items.size()!=refs.size())return false;
        for(int i=0;i<refs.size();i++){
            var ref=refs.get(i);
            var item=items.get(i);
            if(ref.position()!=i+1||!lineage.equals(ref.lineage())||!ref.id().equals(item.path("callId").asString())
                ||!ref.digest().equals(RecallCatalog.digest(JSON.writeValueAsString(item))))return false;
        }
        return true;
    }

    void append(UUID reservation,int ordinal,String lineage,String digest){
        db.sql("""
            INSERT INTO offline_round(reservation_id,ordinal,lineage_digest,envelope_digest,call_ids,result_digests)
            SELECT ?,?,?,?,coalesce(array_agg(call_id ORDER BY position),'{}'),
                coalesce(array_agg(result_digest ORDER BY position),'{}')
            FROM offline_tool_result WHERE reservation_id=? AND ordinal<?
            """).params(reservation,ordinal,lineage,digest,reservation,ordinal).update();
    }

    boolean intact(UUID reservation,String lineage){
        return db.sql("""
            SELECT NOT EXISTS (
              SELECT 1 FROM offline_call c LEFT JOIN offline_round r USING(reservation_id,ordinal)
              WHERE c.reservation_id=? AND c.ordinal>1 AND (
                r.ordinal IS NULL OR r.envelope_digest<>c.request_digest OR r.lineage_digest<>?
                OR r.call_ids<>ARRAY(SELECT call_id FROM offline_tool_result t
                    WHERE t.reservation_id=c.reservation_id AND t.ordinal<c.ordinal ORDER BY position)
                OR r.result_digests<>ARRAY(SELECT result_digest FROM offline_tool_result t
                    WHERE t.reservation_id=c.reservation_id AND t.ordinal<c.ordinal ORDER BY position)
                OR EXISTS(SELECT 1 FROM offline_tool_result t WHERE t.reservation_id=c.reservation_id
                    AND t.ordinal<c.ordinal AND t.lineage_digest<>r.lineage_digest)))
            """).params(reservation,lineage).query(Boolean.class).single();
    }
}

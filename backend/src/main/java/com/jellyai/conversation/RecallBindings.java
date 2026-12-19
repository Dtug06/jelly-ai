package com.jellyai.conversation;
import java.util.*;import com.jellyai.context.*;import org.springframework.jdbc.core.simple.JdbcClient;import tools.jackson.databind.JsonNode;import tools.jackson.databind.json.JsonMapper;
/** Conversation-owned integrity metadata. Serialized bodies remain exclusively in memory. */
public final class RecallBindings {
 public record Lineage(String purpose,UUID source,UUID block,JsonNode metadata){}
 public record Frozen(UUID owner,UUID attempt,UUID reservation,UUID token,long epoch,SyntheticContext.Envelope envelope,List<RecallPacking.Unit> units,List<Lineage> lineage,String lineageDigest){public Frozen{units=List.copyOf(units);lineage=List.copyOf(lineage);}}
 private final JdbcClient jdbc;private final JsonMapper json=JsonMapper.builder().build();
 public RecallBindings(JdbcClient jdbc){this.jdbc=jdbc;}
 public Frozen bind(UUID owner,UUID attempt,UUID reservation,UUID token,long epoch,UUID current,RecallPacking.Packed packed){
  var rows=new ArrayList<Lineage>();var input=current(owner,current);rows.add(input);
  if(jdbc.sql("UPDATE attempt_evidence SET admitted_metadata=CAST(? AS jsonb) WHERE owner=? AND attempt_id=? AND evidence_id=? AND use_purpose='CURRENT_INPUT'").params(input.metadata().toString(),owner,attempt,current).update()!=1)throw new IllegalStateException("Current lineage missing");
  for(var unit:packed.units()){
   for(var support:unit.support()){
   var row=recalled(unit,support);rows.add(row);
   if(unit.derived())jdbc.sql("INSERT INTO attempt_memory_root(owner,attempt_id,block_id,source_id,admitted_metadata) VALUES (?,?,?,?,CAST(? AS jsonb))").params(owner,attempt,unit.block(),support.id(),row.metadata().toString()).update();
   else jdbc.sql("INSERT INTO attempt_evidence(owner,attempt_id,evidence_id,use_purpose,admitted_metadata) VALUES (?,?,?,'RECENT_RECALL',CAST(? AS jsonb))").params(owner,attempt,unit.root().id(),row.metadata().toString()).update();
  }
  }
  String lineageDigest=RecallCatalog.digest(rows.stream().map(r->r.purpose()+":"+r.source()+":"+r.block()+":"+r.metadata()).sorted().collect(java.util.stream.Collectors.joining("\n")));
  jdbc.sql("INSERT INTO attempt_context_binding(owner,attempt_id,reservation_id,lease_token,policy_epoch,envelope_digest,lineage_digest,recall_count,lineage_count,envelope_bytes) VALUES (?,?,?,?,?,?,?,?,?,?)").params(owner,attempt,reservation,token,epoch,RecallCatalog.digest(packed.envelope().serialized()),lineageDigest,packed.units().size(),rows.size(),packed.envelope().units()).update();
  return new Frozen(owner,attempt,reservation,token,epoch,packed.envelope(),packed.units(),rows,lineageDigest);
 }
 public Lineage current(UUID owner,UUID source){
  return jdbc.sql("SELECT e.*,m.content_revision FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER' WHERE e.owner=? AND e.id=? AND e.state='ACTIVE'").params(owner,source).query((r,n)->{
   var values=new TreeMap<String,Object>();values.put("kind","CURRENT_INPUT");values.put("owner",owner.toString());values.put("source",source.toString());values.put("message",r.getObject("message_id",UUID.class).toString());values.put("sourceSeq",r.getLong("source_seq"));values.put("observedAt",r.getTimestamp("observed_at").toInstant().toString());values.put("rootRevision",r.getLong("eligibility_revision"));values.put("messageRevision",r.getLong("content_revision"));return new Lineage("CURRENT_INPUT",source,null,json.readTree(json.writeValueAsString(values)));
  }).single();
 }
 private Lineage recalled(RecallPacking.Unit unit, com.jellyai.evidence.RecallSources.Root root){
  var values=new TreeMap<String,Object>();values.put("kind",root.purpose().name());values.put("owner",root.owner().toString());values.put("source",root.id().toString());values.put("message",root.message().toString());values.put("sourceSeq",root.sequence());values.put("observedAt",root.observed().toString());values.put("rootRevision",root.revision());values.put("messageRevision",root.messageRevision());values.put("fixture",root.fixture());values.put("catalog",root.catalog());values.put("grantRevision",root.grantRevision());values.put("grantEpoch",root.grantEpoch());
  if(unit.derived()){values.put("block",unit.block().toString());values.put("blockVersion",unit.blockVersion());values.put("roots",unit.support().stream().map(r->r.id().toString()).sorted().toList());}
  return new Lineage(root.purpose().name(),root.id(),unit.block(),json.readTree(json.writeValueAsString(values)));
 }

 public boolean valid(Frozen frozen){
  boolean binding=jdbc.sql("SELECT * FROM attempt_context_binding WHERE owner=? AND attempt_id=?").params(frozen.owner(),frozen.attempt()).query((r,n)->
   r.getObject("reservation_id",UUID.class).equals(frozen.reservation())&&r.getObject("lease_token",UUID.class).equals(frozen.token())&&r.getLong("policy_epoch")==frozen.epoch()&&r.getString("envelope_digest").equals(RecallCatalog.digest(frozen.envelope().serialized()))&&r.getString("lineage_digest").equals(frozen.lineageDigest())&&r.getInt("recall_count")==frozen.units().size()&&r.getInt("lineage_count")==frozen.lineage().size()&&r.getInt("envelope_bytes")==frozen.envelope().units()).optional().orElse(false);
  if(!binding)return false;
  var actual=new ArrayList<Lineage>(jdbc.sql("SELECT evidence_id,use_purpose,admitted_metadata::text FROM attempt_evidence WHERE owner=? AND attempt_id=?").params(frozen.owner(),frozen.attempt()).query((r,n)->new Lineage(r.getString(2),r.getObject(1,UUID.class),null,r.getString(3)==null?null:json.readTree(r.getString(3)))).list());
  actual.addAll(jdbc.sql("SELECT source_id,block_id,admitted_metadata::text FROM attempt_memory_root WHERE owner=? AND attempt_id=?").params(frozen.owner(),frozen.attempt()).query((r,n)->new Lineage("DERIVED_RECALL",r.getObject(1,UUID.class),r.getObject(2,UUID.class),json.readTree(r.getString(3)))).list());
  if(actual.size()!=frozen.lineage().size()||!new HashSet<>(actual).equals(new HashSet<>(frozen.lineage())))return false;
  var input=frozen.lineage().stream().filter(r->r.purpose().equals("CURRENT_INPUT")).findFirst().orElseThrow();
  try{return input.equals(current(frozen.owner(),input.source()));}catch(org.springframework.dao.EmptyResultDataAccessException missing){return false;}
 }
}

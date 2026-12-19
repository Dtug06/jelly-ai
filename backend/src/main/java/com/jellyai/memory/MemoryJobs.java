package com.jellyai.memory;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
@Service
public class MemoryJobs {
 public record View(UUID jobId,String state,String outcome,String reason,List<UUID> blockIds){}
 private final JdbcClient jdbc;
 private final com.jellyai.account.OwnerFence gate;
 public MemoryJobs(JdbcClient jdbc){this(jdbc,new com.jellyai.account.OwnerFence());}
 @org.springframework.beans.factory.annotation.Autowired
 public MemoryJobs(JdbcClient jdbc,com.jellyai.account.OwnerFence gate){this.jdbc=jdbc;this.gate=gate;}
 private static final Set<String> STATES=Set.of("QUEUED","RUNNING","RETRY_WAIT","COMPLETED","FAILED");
 private static final String SELECT="""
 SELECT j.id,j.state,j.outcome,j.reason,ARRAY(
  SELECT b.id FROM memory_block b
  JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
  WHERE b.owner=j.owner AND b.job_id=j.id AND b.state='ACTIVE' AND NOT b.archived AND NOT d.archived
  AND b.support_count=(SELECT count(*) FROM memory_support s
   JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id AND e.message_id IS NOT DISTINCT FROM s.message_id
   LEFT JOIN message m ON m.owner=s.owner AND m.id=s.message_id AND m.role='USER'
   WHERE s.owner=b.owner AND s.block_id=b.id AND e.state='ACTIVE' AND e.metadata_visible
   AND e.eligibility_revision=s.eligibility_revision AND (m.content_revision=s.message_revision OR (e.kind IN ('USER_EXPLICIT_TEXT','USER_EDIT_TEXT') AND e.text IS NOT NULL AND s.message_revision=1)))
  AND EXISTS(SELECT 1 FROM memory_block_source r JOIN evidence e ON e.owner=r.owner AND e.id=r.source_id
   LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
   WHERE r.owner=b.owner AND r.block_id=b.id AND r.source_id=b.source_id
   AND e.state='ACTIVE' AND e.metadata_visible=true AND (m.id IS NOT NULL OR e.kind='USER_EXPLICIT_TEXT'))
  ORDER BY b.position,b.id
 ) AS visible_blocks
 FROM memory_job j JOIN account a ON a.id=j.owner AND a.status='ACTIVE' WHERE j.owner=?
 """;
 public View get(UUID owner,UUID id){return gate.withOwner(owner,()->visible(owner,id));}
 private View visible(UUID owner,UUID id){return jdbc.sql(SELECT+" AND j.id=?").params(owner,id).query(this::view).optional().orElseThrow(()->new com.jellyai.conversation.ConversationFault(404,"NOT_FOUND"));}
 public List<View> list(UUID owner,String state){return gate.withOwner(owner,()->visibleList(owner,state));}
 private List<View> visibleList(UUID owner,String state){
  if(state!=null&&!STATES.contains(state))throw new IllegalArgumentException("Invalid job state");
  var query=jdbc.sql(SELECT+(state==null?"":" AND j.state=?")+" ORDER BY j.created_at DESC,j.id DESC LIMIT 20").param(owner);if(state!=null)query.param(state);return query.query(this::view).list();
 }
 private View view(java.sql.ResultSet r,int n)throws java.sql.SQLException{
  var array=(Object[])r.getArray("visible_blocks").getArray();var ids=new ArrayList<UUID>();for(var id:array)ids.add((UUID)id);
  return new View(r.getObject("id",UUID.class),r.getString("state"),r.getString("outcome"),r.getString("reason"),List.copyOf(ids));
 }
}

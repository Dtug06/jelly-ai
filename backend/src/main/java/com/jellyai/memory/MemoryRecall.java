package com.jellyai.memory;
import java.time.*;import java.util.*;import org.springframework.jdbc.core.simple.JdbcClient;import com.jellyai.evidence.*;import com.jellyai.context.RecallCatalog;
/** Memory-owned authorized derived view: direct root metadata, never raw Evidence text. */
public final class MemoryRecall {
 public record Block(UUID id,long version,List<RecallSources.Root> support,boolean core){public Block {support=List.copyOf(support);}}
 private final JdbcClient jdbc;private final RecallSources sources;private final Clock clock;
 public MemoryRecall(JdbcClient jdbc,RecallSources sources,Clock clock){this.jdbc=jdbc;this.sources=sources;this.clock=clock;}
 public List<Block> metadata(RecallSources.Root origin) {
  if(origin.purpose()!=RecallGrants.Purpose.DERIVED_RECALL)return List.of();
  var grants=new HashMap<UUID,RecallSources.Root>();
  for(var r:sources.authorized(origin.owner(),origin.purpose(),clock.instant()))if(Objects.equals(origin.grantedBlock(),r.grantedBlock()))grants.put(r.id(),r);
  if(!origin.equals(grants.get(origin.id())))return List.of();
  record Row(UUID id,long version,int count,UUID root,long eligibility,long message,boolean core) {}
  var rows=jdbc.sql("""
    SELECT b.id,b.version,b.support_count,s.source_id,s.eligibility_revision,s.message_revision,b.priority='CORE'
    FROM memory_block b JOIN memory_block_source l
      ON l.owner=b.owner AND l.block_id=b.id AND l.source_id=b.source_id
    JOIN memory_job j ON j.owner=b.owner AND j.id=b.job_id LEFT JOIN block_recall p ON p.owner=b.owner AND p.block_id=b.id
    JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
    JOIN memory_support s ON s.owner=b.owner AND s.block_id=b.id
    WHERE b.owner=? AND b.source_id=? AND ((? AND j.kind='AUTO' AND p.block_id IS NULL) OR b.id=? ) AND b.state='ACTIVE' AND NOT b.archived AND NOT d.archived
      AND b.edit_source IS NULL AND b.epistemic='USER_REPORTED' AND b.observed_at=?
    ORDER BY b.id,s.source_id
    """).params(origin.owner(),origin.id(),origin.grantedBlock()==null,origin.grantedBlock(),java.sql.Timestamp.from(origin.observed()))
       .query((r,n)->new Row(r.getObject(1,UUID.class),r.getLong(2),r.getInt(3),
              r.getObject(4,UUID.class),r.getLong(5),r.getLong(6),r.getBoolean(7))).list();
  var result=new ArrayList<Block>();
  var groups=rows.stream().collect(java.util.stream.Collectors.groupingBy(Row::id));
  for(var links:groups.values()){
   var first=links.getFirst();
   if(links.size()!=first.count())continue;
   var support=new ArrayList<RecallSources.Root>();
   for(var link:links){
    var root=grants.get(link.root());
    if(root==null || root.revision()!=link.eligibility() || root.messageRevision()!=link.message()
       || !root.fixture().equals(origin.fixture()))break;
    support.add(root);
   }
   if(support.size()==links.size() && support.contains(origin))
    result.add(new Block(first.id(),first.version(),support,first.core()));
  }
  return result;
 }
 public Optional<String> text(RecallSources.Root root,Block block){
  if(!metadata(root).contains(block))return Optional.empty();
  var expected=RecallCatalog.fixture(root.fixture()).orElseThrow().derived();return jdbc.sql("SELECT text FROM memory_block WHERE owner=? AND id=? AND version=? AND state='ACTIVE'").params(root.owner(),block.id(),block.version()).query(String.class).optional().filter(t->expected!=null&&expected.equals(t));
 }
}

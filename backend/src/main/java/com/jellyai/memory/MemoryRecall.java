package com.jellyai.memory;
import java.time.*;import java.util.*;import org.springframework.jdbc.core.simple.JdbcClient;import com.jellyai.evidence.*;import com.jellyai.context.RecallCatalog;
/** Memory-owned authorized derived view: direct root metadata, never raw Evidence text. */
public final class MemoryRecall {
 public record Block(UUID id,long version,Instant observed){}
 private final JdbcClient jdbc;private final RecallSources sources;private final Clock clock;
 public MemoryRecall(JdbcClient jdbc,RecallSources sources,Clock clock){this.jdbc=jdbc;this.sources=sources;this.clock=clock;}
 public Optional<Block> metadata(RecallSources.Root root){
  if(root.purpose()!=RecallGrants.Purpose.DERIVED_RECALL||!sources.authorized(root.owner(),root.purpose(),clock.instant()).contains(root))return Optional.empty();
  return jdbc.sql("SELECT b.id,b.version,b.observed_at FROM memory_block b JOIN memory_block_source r ON r.owner=b.owner AND r.block_id=b.id AND r.source_id=b.source_id JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id WHERE b.owner=? AND b.source_id=? AND b.state='ACTIVE' AND b.priority='NORMAL' AND b.epistemic='USER_REPORTED' AND NOT b.pinned AND b.observed_at=?")
   .params(root.owner(),root.id(),java.sql.Timestamp.from(root.observed())).query((r,n)->new Block(r.getObject(1,UUID.class),r.getLong(2),r.getTimestamp(3).toInstant())).optional();
 }
 public Optional<String> text(RecallSources.Root root,Block block){
  if(!metadata(root).filter(block::equals).isPresent())return Optional.empty();
  var expected=RecallCatalog.fixture(root.fixture()).orElseThrow().derived();return jdbc.sql("SELECT text FROM memory_block WHERE owner=? AND id=? AND version=? AND state='ACTIVE'").params(root.owner(),block.id(),block.version()).query(String.class).optional().filter(t->expected!=null&&expected.equals(t));
 }
}

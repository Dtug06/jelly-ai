package com.jellyai.context;
import java.time.*;import java.util.*;import org.springframework.jdbc.core.simple.JdbcClient;import com.jellyai.account.OwnerPolicies;import com.jellyai.evidence.*;import com.jellyai.memory.MemoryRecall;
/** Context composes purpose-authorized views using finite metadata before raw reads. */
public final class RecallContext {
 private final Clock clock;private final RecallSources sources;private final MemoryRecall memory;
 public RecallContext(JdbcClient jdbc,OwnerPolicies policies,Clock clock){this.clock=clock;sources=new RecallSources(jdbc,policies);memory=new MemoryRecall(jdbc,sources,clock);}
 public RecallPacking.Packed assemble(UUID owner,UUID current,String input,String timezone,String locale){
  return augment(owner,current,input,new SyntheticContext(clock).assemble(input,timezone,locale));
 }
 public RecallPacking.Packed augment(UUID owner,UUID current,String input,SyntheticContext.Envelope mandatory){
  var match=RecallCatalog.match(input);if(match.topics().isEmpty())return new RecallPacking.Packed(mandatory,List.of());
  var candidates=new ArrayList<RecallPacking.Unit>();
  for(var purpose:RecallGrants.Purpose.values()){
   var lane=new ArrayList<RecallPacking.Unit>();
   for(var root:sources.authorized(owner,purpose,clock.instant())){
    var fixture=RecallCatalog.fixture(root.fixture()).orElseThrow();if(root.id().equals(current)||!match.topics().contains(fixture.topic())||match.conflicts().contains(fixture.id()))continue;
    if(purpose==RecallGrants.Purpose.DERIVED_RECALL) {
     for (var b : memory.metadata(root)) {
      if (b.support().stream().anyMatch(s -> s.id().equals(current)||match.conflicts().contains(s.fixture()))) continue;
      lane.add(new RecallPacking.Unit(root,b.id(),b.version(),"",b.core()?0:fixture.priority(),b.support()));
     }
    }
    else lane.add(new RecallPacking.Unit(root,null,0,"",fixture.priority()));
   }
   for(var candidate:lane.stream().sorted(RecallPacking.ORDER).limit(12).toList()){
    var text=candidate.derived()?memory.text(candidate.root(),new MemoryRecall.Block(candidate.block(),candidate.blockVersion(),candidate.support(),candidate.priority()==0)):sources.recentText(candidate.root(),clock.instant());
    text.ifPresent(t->candidates.add(new RecallPacking.Unit(candidate.root(),candidate.block(),candidate.blockVersion(),t,candidate.priority(),candidate.support())));
   }
  }
  return RecallPacking.pack(mandatory,candidates);
 }
 /** Full frozen set validation. Recent bodies are not reloaded; revisions prove identity. */
 public boolean valid(UUID owner,List<RecallPacking.Unit> units,Instant now){
  for(var unit:units){if(!unit.root().owner().equals(owner)||!sources.authorized(owner,unit.root().purpose(),now).contains(unit.root()))return false;
   var fixture=RecallCatalog.fixture(unit.root().fixture()).orElse(null);if(fixture==null)return false;
   if(unit.derived()){
    if(!memory.text(unit.root(),new MemoryRecall.Block(unit.block(),unit.blockVersion(),unit.support(),unit.priority()==0)).filter(unit.text()::equals).isPresent())return false;
   }else if(!fixture.input().equals(unit.text()))return false;
  }return temporal(units,now);
 }
 public static boolean temporal(List<RecallPacking.Unit> units,Instant now){return units.stream().allMatch(u->u.derived()||RecallGrants.recent(u.root().observed(),now));}
}

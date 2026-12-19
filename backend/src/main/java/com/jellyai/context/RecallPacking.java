package com.jellyai.context;
import java.util.*;import com.jellyai.evidence.*;import java.nio.charset.StandardCharsets;import tools.jackson.databind.json.JsonMapper;import tools.jackson.databind.node.ObjectNode;
/** Fixed whole-item selection; mandatory bytes are unchanged when recall is empty. */
public final class RecallPacking {
 public record Unit(RecallSources.Root root,UUID block,long blockVersion,String text,int priority,List<RecallSources.Root> support){
  public Unit { support=List.copyOf(support); }
  public Unit(RecallSources.Root root,UUID block,long blockVersion,String text,int priority){
   this(root,block,blockVersion,text,priority,List.of(root));
  }
  public boolean derived(){return root.purpose()==RecallGrants.Purpose.DERIVED_RECALL;}
  public UUID stableId(){return derived()?block:root.id();}
 }
 public record Packed(SyntheticContext.Envelope envelope,List<Unit> units){public Packed{units=List.copyOf(units);}}
 public static final Comparator<Unit> ORDER=Comparator.comparingInt(Unit::priority).thenComparing(u->u.root().observed(),Comparator.reverseOrder()).thenComparingInt(u->u.derived()?0:1).thenComparing(u->u.stableId().toString());
 public static Packed pack(SyntheticContext.Envelope mandatory,List<Unit> candidates){
  var sorted=candidates.stream().sorted(ORDER).toList();var derivedRoots=new HashSet<UUID>();
  sorted.stream().filter(Unit::derived).forEach(u->u.support().forEach(r->derivedRoots.add(r.id())));
  var admitted=new ArrayList<Unit>();var snippets=new HashSet<String>();var roots=new HashSet<UUID>();var serialized=mandatory;int raw=0,derived=0;
  for(Unit unit:sorted){
   if(admitted.size()>=4)break;if((unit.derived()?derived:raw)>=2||unit.support().stream().anyMatch(r->roots.contains(r.id()))||(!unit.derived()&&derivedRoots.contains(unit.root().id())))continue;
   String normalized=RecallCatalog.normalize(unit.text());if(normalized.isEmpty()||snippets.contains(normalized))continue;
   var proposed=new ArrayList<>(admitted);proposed.add(unit);var envelope=serialize(mandatory,proposed);if(envelope.units()>12000)continue;
   admitted.add(unit);unit.support().forEach(r->roots.add(r.id()));snippets.add(normalized);serialized=envelope;if(unit.derived())derived++;else raw++;
  }
  return new Packed(serialized,admitted);
 }
 private static SyntheticContext.Envelope serialize(SyntheticContext.Envelope mandatory,List<Unit> units){
  var json=JsonMapper.builder().build();var items=new ArrayList<Map<String,Object>>();
  for(Unit u:units){var item=new LinkedHashMap<String,Object>();item.put("kind",u.root().purpose().name());item.put("handle","R"+(items.size()+1));item.put("observedAt",u.root().observed().toString());item.put("text",u.text());items.add(item);}
  var root=(ObjectNode)json.readTree(mandatory.serialized());root.set("recall",json.readTree(json.writeValueAsString(items)));String text=json.writeValueAsString(root);
  return new SyntheticContext.Envelope(text,text.getBytes(StandardCharsets.UTF_8).length,mandatory.identityVersion(),mandatory.identityHash());
 }
 private RecallPacking(){}
}

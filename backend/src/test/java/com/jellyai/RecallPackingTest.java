package com.jellyai;
import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;import java.util.*;import java.time.*;import com.jellyai.context.*;import com.jellyai.evidence.*;
class RecallPackingTest {
 RecallPacking.Unit unit(int id,boolean derived,String text,int priority){var owner=new UUID(0,1);var root=new RecallSources.Root(owner,new UUID(0,id),new UUID(1,id),id,Instant.parse("2026-12-18T00:00:00Z"),1,1,"preference",RecallCatalog.VERSION,1,1,derived?RecallGrants.Purpose.DERIVED_RECALL:RecallGrants.Purpose.RECENT_RECALL);return new RecallPacking.Unit(root,derived?new UUID(2,id):null,derived?1:0,text,priority);}
 SyntheticContext.Envelope base(String input){return new SyntheticContext(Clock.fixed(Instant.parse("2026-12-18T00:00:01Z"),ZoneOffset.UTC)).assemble(input,"UTC","vi-VN");}
 @Test void admitsBothLanesWithStableRankingRootPreferenceDedupAndCaps(){
  var mandatory=base("How should you explain code to me?");var derived=unit(2,true,"Diagrams before code.",1);var rawDuplicate=unit(2,false,"Raw same root.",1);var rawB=unit(3,false,"Summary after examples.",2);
  var packed=RecallPacking.pack(mandatory,List.of(rawB,rawDuplicate,derived));assertEquals(List.of(derived,rawB),packed.units(),"Eligible derived root plus distinct raw root must both enter, in approved rank order");
  assertEquals(packed.envelope(),RecallPacking.pack(mandatory,List.of(derived,rawDuplicate,rawB)).envelope());
  var mapper=tools.jackson.databind.json.JsonMapper.builder().build();var tree=mapper.readTree(packed.envelope().serialized());assertEquals("How should you explain code to me?",tree.get("input").get("text").asString());assertEquals("R1",tree.get("recall").get(0).get("handle").asString());assertEquals("DERIVED_RECALL",tree.get("recall").get(0).get("kind").asString());assertTrue(tree.get("recall").get(0).has("observedAt"));
  var many=RecallPacking.pack(mandatory,List.of(unit(8,true,"d8",1),unit(7,true,"d7",1),unit(6,true,"d6",1),unit(5,false,"r5",1),unit(4,false,"r4",1),unit(3,false,"r3",1)));assertEquals(4,many.units().size());assertEquals(2,many.units().stream().filter(RecallPacking.Unit::derived).count());assertEquals(new UUID(2,6),many.units().get(0).stableId());
  assertEquals(1,RecallPacking.pack(mandatory,List.of(unit(1,true,"TÓM TẮT",1),unit(9,false,"to\u0301m ta\u0306\u0301t",2))).units().size());
 }
 @Test void skipsWholeOversizedOptionalUtf8UnitAndContinuesWithoutChangingMandatory(){
  var mandatory=base("界".repeat(1500));var oversized=unit(1,false,"界".repeat(2500),1);var small=unit(2,true,"A small approved synthetic unit.",2);var packed=RecallPacking.pack(mandatory,List.of(oversized,small));assertEquals(List.of(small),packed.units());assertTrue(packed.envelope().units()<=12000);assertEquals(packed.envelope().units(),packed.envelope().serialized().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);assertEquals(mandatory,RecallPacking.pack(mandatory,List.of()).envelope());
 }
}

package com.jellyai;
import com.jellyai.memory.MemoryPlan;
import static com.jellyai.memory.MemoryPlan.Verdict.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class MemoryPlanTest {
 @Test void validatesOneGroundedBlock(){
  var validator=new MemoryPlan();
  assertEquals(CREATE,validator.validate(MemoryPlan.VALID,true));
  assertEquals(NOOP,validator.validate("{\"changes\":[]}",false));
  assertEquals(INVALID,validator.validate(MemoryPlan.VALID.replace(MemoryPlan.CLAIM,"The user prefers audio."),true));
  assertEquals(INVALID,validator.validate(MemoryPlan.VALID,false));
  assertEquals(DENIED,validator.validate(MemoryPlan.VALID.replace("S1","ASSISTANT"),true));
  assertEquals(DENIED,validator.validate(MemoryPlan.VALID.replace("S1","ASSISTANT").replace("\"priority\":\"NORMAL\"","\"priority\":\"NORMAL\",\"extra\":true"),true));
  assertEquals(INVALID,validator.validate(MemoryPlan.VALID.replace(MemoryPlan.CLAIM,"Invented claim").replace("\"priority\":\"NORMAL\"","\"priority\":\"NORMAL\",\"extra\":true"),true));
  assertEquals(REPAIRABLE,validator.validate("{",true));
  assertEquals(REPAIRABLE,validator.validate(MemoryPlan.VALID.replace("\"priority\":\"NORMAL\"","\"priority\":\"NORMAL\",\"extra\":true"),true));
  assertEquals(REPAIRABLE,validator.validate("{\"changes\":[],\"changes\":[]}",true));
  assertEquals(INVALID,validator.validate(MemoryPlan.VALID.replace("NORMAL","CORE"),true));
  assertEquals(INVALID,validator.validate(MemoryPlan.VALID.replace("USER_REPORTED","FACT"),true));
  assertEquals(REPAIRABLE,validator.validate(" ".repeat(2001),true));
  assertEquals(REPAIRABLE,validator.validate(MemoryPlan.VALID.replace("}]}","},"+MemoryPlan.VALID.substring(12)),true));
 }
 @Test void unsupportedIdentifiableClaimCannotBecomeSchemaRepair(){
  var validator=new MemoryPlan();
  for(String proposal:java.util.List.of(
   MemoryPlan.VALID.replace("\"op\":\"UPSERT_BLOCK\",", ""),
   MemoryPlan.VALID.replace("\"priority\":\"NORMAL\"", "\"priority\":\"NORMAL\",\"extra\":true"),
   "{\"changes\":[{\"text\":\""+MemoryPlan.CLAIM+"\"}]}"
  )) assertEquals(INVALID,validator.validate(proposal,false),"A quote-only oracle never permits this claim, even with malformed structure");
  assertEquals(NOOP,validator.validate("{\"changes\":[]}",false));
  assertEquals(REPAIRABLE,validator.validate("{\"changes\":[{}]}",false));
 }
 @Test void consumesApprovedDeclarativeOracleAndUnsupportedCase()throws Exception{
  var mapper=tools.jackson.databind.json.JsonMapper.builder().build();var declarations=mapper.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("../docs/tasks/fixtures/S1-03/scenarios.json")));var fixture=declarations.get("allowlist").get(0);var owner=java.util.UUID.randomUUID();var source=java.util.UUID.randomUUID();var registry=new com.jellyai.memory.SyntheticMemoryFixtures(owner+":"+source+":"+fixture.get("id").asString());assertEquals(fixture.get("text").asString(),registry.find(owner,source).orElseThrow().input());var validator=new MemoryPlan();assertEquals(CREATE,validator.validate(fixture.get("oracle").toString(),true));
  boolean exercised=false;for(var scenario:declarations.get("cases"))if(scenario.get("id").asString().equals("unsupported")){assertEquals(INVALID,validator.validate(scenario.get("given").get("plan").toString(),true));exercised=true;}assertTrue(exercised);
 }
}

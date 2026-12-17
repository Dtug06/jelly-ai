package com.jellyai.memory;

/** Finite synthetic plan boundary. */
public final class MemoryPlan {
 public enum Verdict { CREATE, NOOP, REPAIRABLE, INVALID, DENIED }
 public static final String CLAIM="The user reports preferring diagrams before code.";
 public static final String VALID="{\"changes\":[{\"op\":\"UPSERT_BLOCK\",\"id\":\"b1\",\"documentId\":\"d1\",\"text\":\""+CLAIM+"\",\"priority\":\"NORMAL\",\"epistemic\":\"USER_REPORTED\",\"sourceRefs\":[\"S1\"]}]}";
 public Verdict validate(String proposal, boolean permitsClaim) {
  if(proposal==null||proposal.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>2000)return Verdict.REPAIRABLE;
  try {
   var mapper=tools.jackson.databind.json.JsonMapper.builder().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
   var root=mapper.readTree(proposal);
   if(root.isObject()&&root.has("changes")&&root.get("changes").isArray())for(var candidate:root.get("changes")){
    if(!candidate.isObject())continue;
    if(candidate.has("sourceRefs")&&!candidate.get("sourceRefs").equals(mapper.readTree("[\"S1\"]")))return Verdict.DENIED;
    if(candidate.has("documentId")&&!candidate.get("documentId").asString().equals("d1"))return Verdict.DENIED;
    if(candidate.has("text")&&(!permitsClaim||!candidate.get("text").asString().equals(CLAIM)))return Verdict.INVALID;
    if(candidate.has("priority")&&!candidate.get("priority").asString().equals("NORMAL"))return Verdict.INVALID;
    if(candidate.has("epistemic")&&!candidate.get("epistemic").asString().equals("USER_REPORTED"))return Verdict.INVALID;
   }
   if(!fields(root,java.util.Set.of("changes"))||!root.get("changes").isArray()||root.get("changes").size()>1)return Verdict.REPAIRABLE;
   if(root.get("changes").isEmpty())return Verdict.NOOP;
   var change=root.get("changes").get(0);
   if(!fields(change,java.util.Set.of("op","id","documentId","text","priority","epistemic","sourceRefs")))return Verdict.REPAIRABLE;
   if(!change.get("sourceRefs").equals(mapper.readTree("[\"S1\"]"))||!change.get("documentId").asString().equals("d1"))return Verdict.DENIED;
   if(!permitsClaim)return Verdict.INVALID;
   return root.equals(mapper.readTree(VALID))?Verdict.CREATE:Verdict.INVALID;
  }catch(RuntimeException failure){return Verdict.REPAIRABLE;}
 }
 private boolean fields(tools.jackson.databind.JsonNode value,java.util.Set<String> expected){
  if(value==null||!value.isObject())return false;
  var actual=new java.util.HashSet<String>();value.propertyNames().forEach(actual::add);return actual.equals(expected);
 }
}

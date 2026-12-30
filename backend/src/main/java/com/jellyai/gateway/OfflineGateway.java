package com.jellyai.gateway;

import com.jellyai.context.SyntheticContext.Envelope;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Offline fixture adapter: no network, tools, persistence or automatic retry. */
@Service
public class OfflineGateway implements ModelGateway {
 private final Clock clock;
 private final String scenario;
 private final long delayMillis;
 @Value("${jelly.s3.offline:false}") private boolean offline;
 public OfflineGateway(Clock clock,@Value("${jelly.mock.scenario:success}") String scenario,
                       @Value("${jelly.mock.delay-ms:1000}") long delayMillis){
  if(!Set.of("success","recall-proof","finished-empty","error","partial-eof","timeout","cancel","unexpected-tool").contains(scenario)||delayMillis<0)throw new IllegalArgumentException("Invalid offline gateway configuration");
  this.clock=clock;this.scenario=scenario;this.delayMillis=delayMillis;
 }
 public Result generate(Envelope request,Instant deadline,BooleanSupplier cancelled){
  long started=System.nanoTime();
  long remaining=Math.max(0,Duration.between(clock.instant(),deadline).toNanos());
  while(true){
   if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())return new Result(Kind.CANCELLED,null,null,Usage.unknown());
   long elapsed=System.nanoTime()-started;
   if(!clock.instant().isBefore(deadline)||elapsed>=remaining)return failure("DEADLINE_EXCEEDED",Usage.unknown());
   if(elapsed/1_000_000>=delayMillis)break;
   try{Thread.sleep(Math.min(10,delayMillis-elapsed/1_000_000));}
   catch(InterruptedException e){Thread.currentThread().interrupt();return new Result(Kind.CANCELLED,null,null,Usage.unknown());}
  }
  return switch(scenario){
   case "recall-proof" -> recallProof(request);
   case "success" -> offline?script(request):complete("Phản hồi mock.",request.units());
   case "finished-empty" -> complete("",request.units());
   case "error" -> failure("PROVIDER_UNAVAILABLE",Usage.unknown());
   case "partial-eof" -> failure("INCOMPLETE_OUTPUT",new Usage(UsageKind.KNOWN,request.units(),4));
   case "timeout" -> failure("DEADLINE_EXCEEDED",Usage.unknown());
   case "cancel" -> new Result(Kind.CANCELLED,null,null,Usage.unknown());
   case "unexpected-tool" -> failure("UNEXPECTED_TOOL_PROPOSAL",Usage.unknown());
   default -> throw new IllegalStateException("Invalid offline gateway configuration");
  };
 }
 private static Result script(Envelope request){
  var json=new tools.jackson.databind.json.JsonMapper();
  var root=json.readTree(request.serialized());
  if(!"Synthetic bulletin".equals(root.path("input").path("text").asString("")))
   return failure("UNEXPECTED_TOOL_PROPOSAL",Usage.unknown());
  if(!root.has("toolResults")){
   var calls=java.util.List.of(new ToolCall("r","web_fetch",java.util.Map.of("url","https://news.example.test/")));
   return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
     json.writeValueAsBytes(calls).length),calls);
  }
  var item=root.path("toolResults").path(0);
  if("SUCCESS".equals(item.path("status").asString(""))&&"web_fetch".equals(item.path("tool").asString(""))
     &&"S1".equals(item.path("data").path("sourceId").asString(""))
     &&"The exhibit opens at 09:00.".equals(item.path("data").path("text").asString("")))
   return complete("The exhibit opens at 09:00. [S1]",request.units());
  return failure("INCOMPLETE_OUTPUT",Usage.unknown());
 }
 private static Result recallProof(Envelope request){
  try{
   if(request.units()!=request.serialized().getBytes(StandardCharsets.UTF_8).length||request.units()>12000)return failure("BUDGET_EXCEEDED",Usage.unknown());
   var root=tools.jackson.databind.json.JsonMapper.builder().build().readTree(request.serialized());if(!root.has("input")||!root.has("identity")||!root.has("runtime"))return failure("INTERNAL_ERROR",Usage.unknown());
   var units=root.get("recall");var parts=new java.util.ArrayList<String>();var kinds=new java.util.ArrayList<String>();var handles=new java.util.ArrayList<String>();int recent=0,derived=0;
   if(units!=null){if(!units.isArray()||units.size()>4)return failure("INTERNAL_ERROR",Usage.unknown());for(var unit:units){
    String kind=unit.get("kind").asString(),handle=unit.get("handle").asString(),text=unit.get("text").asString();Instant.parse(unit.get("observedAt").asString());
    if(!handle.equals("R"+(parts.size()+1))||text==null||text.isEmpty())return failure("INTERNAL_ERROR",Usage.unknown());
    if(kind.equals("RECENT_RECALL")){if(++recent>2||text.getBytes(StandardCharsets.UTF_8).length>8000)return failure("BUDGET_EXCEEDED",Usage.unknown());}
    else if(kind.equals("DERIVED_RECALL")){if(++derived>2||text.getBytes(StandardCharsets.UTF_8).length>2000)return failure("BUDGET_EXCEEDED",Usage.unknown());}
    else return failure("INTERNAL_ERROR",Usage.unknown());
    parts.add(kind+"["+handle+"]="+text);kinds.add(kind);handles.add(handle);
   }}
   String response=parts.isEmpty()?"Mock recall: NONE.":"Mock recall: "+String.join(" | ",parts);if(response.getBytes(StandardCharsets.UTF_8).length>2000)return failure("BUDGET_EXCEEDED",Usage.unknown());
   // Test-only synthetic proof: bounded kind/handle/count/digest, never prompt bodies.
   System.out.println("S104_MOCK count="+parts.size()+" kinds="+String.join(",",kinds)+" handles="+String.join(",",handles)+" digest="+com.jellyai.context.RecallCatalog.digest(request.serialized()));
   return complete(response,request.units());
  }catch(RuntimeException invalid){return failure("INTERNAL_ERROR",Usage.unknown());}
 }
 private static Result complete(String text,int input){return new Result(Kind.COMPLETE,text,null,new Usage(UsageKind.KNOWN,input,text.getBytes(StandardCharsets.UTF_8).length));}
 private static Result failure(String code,Usage usage){return new Result(Kind.FAILURE,null,code,usage);}
}

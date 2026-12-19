package com.jellyai.gateway;
import com.jellyai.memory.MemoryPlan;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
/** No network, tools, domain mutation or fallback. Configuration belongs to server fixture. */
@Component
public final class OfflineMemory implements MemoryGateway {
 private final String scenario;
 public OfflineMemory(@Value("${jelly.memory.mock.scenario:success}") String scenario){
  if(!Set.of("success","noop","malformed-then-valid","invalid","transient","timeout","cancel").contains(scenario))throw new IllegalArgumentException("Unknown Memory mock");this.scenario=scenario;
 }
 public ModelGateway.Result synthesize(Request request,Instant deadline,BooleanSupplier cancelled){
  if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())return new ModelGateway.Result(ModelGateway.Kind.CANCELLED,null,null,ModelGateway.Usage.unknown());
  if(request.json()==null||request.inputBytes()!=request.json().getBytes(StandardCharsets.UTF_8).length||request.inputBytes()>8000)return failure("BUDGET_EXCEEDED");
  return switch(scenario){
   case "transient"->failure("PROVIDER_UNAVAILABLE");
   case "timeout"->failure("DEADLINE_EXCEEDED");
   case "cancel"->new ModelGateway.Result(ModelGateway.Kind.CANCELLED,null,null,ModelGateway.Usage.unknown());
   default->{
    String text=switch(scenario){
     case "noop"->"{\"changes\":[]}";
     case "invalid"->MemoryPlan.VALID.replace(MemoryPlan.CLAIM,"The user prefers audio.");
     case "malformed-then-valid"->request.repairReason()==null?"{":MemoryPlan.VALID;
     default->MemoryPlan.VALID;
    };
    if (MemoryPlan.VALID.equals(text)) {
     var input=tools.jackson.databind.json.JsonMapper.builder().build().readTree(request.json()).path("text").asString("");
     if(MemoryPlan.QUOTED_SWITCH.equals(input)){
      text=MemoryPlan.NO_CHANGE;
     }else if(MemoryPlan.TUTORIAL.equals(input)){
      text=request.support()==null ? MemoryPlan.NO_CHANGE : MemoryPlan.grounded(MemoryPlan.TUTORIAL_CLAIM,true);
     }else text=MemoryPlan.grounded(MemoryPlan.expectedClaim(input),request.support()!=null);
    }
    yield new ModelGateway.Result(ModelGateway.Kind.COMPLETE,text,null,new ModelGateway.Usage(ModelGateway.UsageKind.KNOWN,request.inputBytes(),text.getBytes(StandardCharsets.UTF_8).length));
   }
  };
 }
 private ModelGateway.Result failure(String code){return new ModelGateway.Result(ModelGateway.Kind.FAILURE,null,code,ModelGateway.Usage.unknown());}
}

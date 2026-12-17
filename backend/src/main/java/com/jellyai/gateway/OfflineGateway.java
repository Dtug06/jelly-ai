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
 public OfflineGateway(Clock clock,@Value("${jelly.mock.scenario:success}") String scenario,
                       @Value("${jelly.mock.delay-ms:1000}") long delayMillis){
  if(!Set.of("success","finished-empty","error","partial-eof","timeout","cancel","unexpected-tool").contains(scenario)||delayMillis<0)throw new IllegalArgumentException("Invalid offline gateway configuration");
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
   case "success" -> complete("Phản hồi mock.",request.units());
   case "finished-empty" -> complete("",request.units());
   case "error" -> failure("PROVIDER_UNAVAILABLE",Usage.unknown());
   case "partial-eof" -> failure("INCOMPLETE_OUTPUT",new Usage(UsageKind.KNOWN,request.units(),4));
   case "timeout" -> failure("DEADLINE_EXCEEDED",Usage.unknown());
   case "cancel" -> new Result(Kind.CANCELLED,null,null,Usage.unknown());
   case "unexpected-tool" -> failure("UNEXPECTED_TOOL_PROPOSAL",Usage.unknown());
   default -> throw new IllegalStateException("Invalid offline gateway configuration");
  };
 }
 private static Result complete(String text,int input){return new Result(Kind.COMPLETE,text,null,new Usage(UsageKind.KNOWN,input,text.getBytes(StandardCharsets.UTF_8).length));}
 private static Result failure(String code,Usage usage){return new Result(Kind.FAILURE,null,code,usage);}
}

package com.jellyai.gateway;
import com.jellyai.context.SyntheticContext.Envelope;
import java.time.Instant;
import java.util.function.BooleanSupplier;
public interface ModelGateway {
 enum Kind { COMPLETE, FAILURE, CANCELLED, TOOL_BATCH }
 enum UsageKind { KNOWN, UNKNOWN }
 record Usage(UsageKind kind,Integer inputUnits,Integer outputUnits,java.util.UUID proofId){
  public Usage(UsageKind kind,Integer inputUnits,Integer outputUnits){
   this(kind,inputUnits,outputUnits,kind==UsageKind.KNOWN?java.util.UUID.randomUUID():null);
  }
  public static Usage unknown(){return new Usage(UsageKind.UNKNOWN,null,null);}
 }
 record ToolCall(String id,String name,java.util.Map<String,Object> arguments){
  public ToolCall{if(arguments!=null)arguments=java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));}
 }
 record Result(Kind kind,String text,String code,Usage usage,java.util.List<ToolCall> calls){
  public Result{calls=calls==null?java.util.List.of():java.util.List.copyOf(calls);}
  public Result(Kind kind,String text,String code,Usage usage){this(kind,text,code,usage,java.util.List.of());}
 }
 Result generate(Envelope request,Instant deadline,BooleanSupplier cancelled);
}

package com.jellyai.gateway;
import java.time.*;
import java.util.function.BooleanSupplier;
/** Typed Memory extension of the provider-neutral boundary, separate from chat generation. */
public interface MemoryGateway {
 record Support(String kind,java.util.UUID block,long version,java.util.List<java.util.UUID> roots,
                long grantRevision,String fingerprint,String text){
  public Support {roots=java.util.List.copyOf(roots);}
 }
 record Request(String json,int inputBytes,String repairReason,Support support){
  public Request(String json,int inputBytes,String repairReason){this(json,inputBytes,repairReason,null);}
 }
 ModelGateway.Result synthesize(Request request,Instant deadline,BooleanSupplier cancelled);
}

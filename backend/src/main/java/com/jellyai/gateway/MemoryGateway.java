package com.jellyai.gateway;
import java.time.*;
import java.util.function.BooleanSupplier;
/** Typed Memory extension of the provider-neutral boundary, separate from chat generation. */
public interface MemoryGateway {
 record Request(String json,int inputBytes,String repairReason){}
 ModelGateway.Result synthesize(Request request,Instant deadline,BooleanSupplier cancelled);
}

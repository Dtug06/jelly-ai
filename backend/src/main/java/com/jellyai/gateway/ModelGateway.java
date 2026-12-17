package com.jellyai.gateway;
import com.jellyai.context.SyntheticContext.Envelope;
import java.time.Instant;
import java.util.function.BooleanSupplier;
public interface ModelGateway {
 enum Kind { COMPLETE, FAILURE, CANCELLED }
 enum UsageKind { KNOWN, UNKNOWN }
 record Usage(UsageKind kind,Integer inputUnits,Integer outputUnits){
  public static Usage unknown(){return new Usage(UsageKind.UNKNOWN,null,null);}
 }
 record Result(Kind kind,String text,String code,Usage usage){}
 Result generate(Envelope request,Instant deadline,BooleanSupplier cancelled);
}

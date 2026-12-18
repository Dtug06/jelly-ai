package com.jellyai;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;import com.jellyai.context.*;import com.jellyai.gateway.*;
class RecallGatewayTest {
 @Test void proofResponseIsComputedFromActualSerializedUnitsAndChangesWhenEitherLaneIsRemoved(){
  var clock=Clock.fixed(Instant.parse("2026-12-18T00:00:01Z"),ZoneOffset.UTC);var fixtures=new RecallPackingTest();var mandatory=fixtures.base("How should you explain code to me?");var a=fixtures.unit(1,true,com.jellyai.memory.MemoryPlan.CLAIM,1);var b=fixtures.unit(2,false,"I prefer a short summary after examples.",2);var request=RecallPacking.pack(mandatory,List.of(a,b)).envelope();var gateway=new OfflineGateway(clock,"recall-proof",0);
  var paired=gateway.generate(request,clock.instant().plusSeconds(120),()->false);assertEquals(ModelGateway.Kind.COMPLETE,paired.kind());assertEquals("Mock recall: DERIVED_RECALL[R1]="+a.text()+" | RECENT_RECALL[R2]="+b.text(),paired.text(),"Mock proof must be computed from the actual admitted units, not a fixture flag");
  var one=gateway.generate(RecallPacking.pack(mandatory,List.of(a)).envelope(),clock.instant().plusSeconds(120),()->false);assertNotEquals(paired.text(),one.text());assertFalse(one.text().contains(b.text()));assertEquals("Mock recall: NONE.",gateway.generate(mandatory,clock.instant().plusSeconds(120),()->false).text());
  assertEquals(request.units(),paired.usage().inputUnits());assertEquals(paired.text().getBytes(java.nio.charset.StandardCharsets.UTF_8).length,paired.usage().outputUnits());
 }
}

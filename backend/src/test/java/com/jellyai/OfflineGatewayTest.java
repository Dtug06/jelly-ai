package com.jellyai;
import com.jellyai.gateway.*;
import com.jellyai.context.SyntheticContext;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
class OfflineGatewayTest {
 private final Instant now=Instant.parse("2026-12-16T12:00:00Z");
 private final Clock clock=Clock.fixed(now,ZoneOffset.UTC);
 @Test @SuppressWarnings("unchecked") void returnsApprovedTypedOfflineOutcomesWithoutPartialText() throws Exception {
  var fixture=JsonMapper.builder().build().readValue(Files.readString(Path.of("../docs/tasks/fixtures/S1-02/contracts.json")),Map.class);
  var envelope=new SyntheticContext(clock).assemble("  Chào bạn\n","Asia/Ho_Chi_Minh","vi-VN");
  for(var item:(List<Map<String,Object>>)fixture.get("gatewayCases")){
   var expected=(Map<String,Object>)item.get("result");
   var actual=new OfflineGateway(clock,(String)item.get("scenario"),0).generate(envelope,now.plusSeconds(120),()->false);
   assertNotNull(actual,item.get("scenario").toString());
   assertEquals(expected.get("kind"),actual.kind().name());assertEquals(expected.get("text"),actual.text());assertEquals(expected.get("code"),actual.code());
   var usage=(Map<String,Object>)expected.get("usage");assertEquals(usage.get("kind"),actual.usage().kind().name());
   assertEquals(usage.get("inputUnits"),actual.usage().inputUnits());assertEquals(usage.get("outputUnits"),actual.usage().outputUnits());
  }
 }
 @Test void cancellationAndExactDeadlinePreventCompletedResult(){
  var envelope=new SyntheticContext(clock).assemble("synthetic","Asia/Ho_Chi_Minh","vi-VN");
  assertEquals(ModelGateway.Kind.CANCELLED,new OfflineGateway(clock,"success",0).generate(envelope,now.plusSeconds(120),()->true).kind());
  var expired=new OfflineGateway(clock,"success",0).generate(envelope,now,()->false);
  assertEquals(ModelGateway.Kind.FAILURE,expired.kind());assertEquals("DEADLINE_EXCEEDED",expired.code());
 }
}

package com.jellyai;
import com.jellyai.context.SyntheticContext;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
class SyntheticContextTest {
 private final SyntheticContext context=new SyntheticContext(Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"),ZoneOffset.UTC));
 @SuppressWarnings("unchecked") private Map<String,Object> fixture() throws Exception {
  return JsonMapper.builder().build().readValue(Files.readString(Path.of("../docs/tasks/fixtures/S1-02/contracts.json")),Map.class);
 }
 @Test @SuppressWarnings("unchecked") void exactApprovedEnvelopeAndCanon() throws Exception {
  var expected=(Map<String,Object>)fixture().get("envelope");
  var actual=context.assemble("  Chào bạn\n","Asia/Ho_Chi_Minh","vi-VN");
  assertNotNull(actual,"Mandatory canon/runtime/current input must be assembled");
  assertEquals(expected.get("serialized"),actual.serialized());assertEquals(expected.get("units"),actual.units());
  assertEquals("jelly-canon-v1",actual.identityVersion());
  assertEquals("a1cbcbfe9d321bf892925e34d0b6d4c86c209b415315fcde3772eca4cd80f5f7",actual.identityHash());
 }
 @Test @SuppressWarnings("unchecked") void enforcesAllApprovedUnicodeAndEnvelopeFixtures() throws Exception {
  for(var item:(List<Map<String,Object>>)fixture().get("inputCases")){
   String text=(String)item.get("text");
   if(item.containsKey("generator")){var g=(Map<String,Object>)item.get("generator");text=((String)g.get("repeat")).repeat((Integer)g.get("count"));}
   final String input=text;
   if((Integer)item.get("expectedSemanticStatus")==422)assertThrows(IllegalArgumentException.class,()->context.assemble(input,"Asia/Ho_Chi_Minh","vi-VN"),item.get("id").toString());
   else {var result=context.assemble(input,"Asia/Ho_Chi_Minh","vi-VN");assertNotNull(result);assertEquals(item.get("envelopeUnits"),result.units(),item.get("id").toString());}
  }
 }
 @Test void rejectsNullAndBlankWithoutInventedNormalization(){
  for(String blank:List.of(""," \t\r\n","\u2000\u202f","\u0085")) assertThrows(IllegalArgumentException.class,()->context.assemble(blank,"Asia/Ho_Chi_Minh","vi-VN"));
  assertThrows(IllegalArgumentException.class,()->context.assemble(null,"Asia/Ho_Chi_Minh","vi-VN"));
 }
}

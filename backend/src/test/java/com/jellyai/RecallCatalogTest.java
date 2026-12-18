package com.jellyai;
import com.jellyai.context.RecallCatalog;import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;import java.util.Set;
class RecallCatalogTest {
 @Test void recognizesOnlyFiniteWholePatternsAndExplicitUnquotedCorrection(){
  assertEquals(Set.of("diagram-order","summary-order"),RecallCatalog.match("How should you explain code to me?").topics(),"Declared exact query must select the approved topics");
  assertEquals(RecallCatalog.match("How should you explain code to me?"),RecallCatalog.match("CÁCH GIẢI THÍCH MÃ"));
  assertEquals("cach giai thich ma",RecallCatalog.normalize("Ca\u0301ch gia\u0309i thi\u0301ch ma\u0303"));
  var correction=RecallCatalog.match("Correction: show code before diagrams.");assertEquals(Set.of("preference"),correction.conflicts());assertTrue(correction.topics().contains("summary-order"),"Mapped correction cannot suppress unrelated B");
  for(String quote:java.util.List.of("A fictional character says: Correction: show code before diagrams.","\"Correction: show code before diagrams.\"","> Correction: show code before diagrams.","show code first, I guess"))assertTrue(RecallCatalog.match(quote).conflicts().isEmpty());
  assertTrue(RecallCatalog.match("How should you explain code to me? and weather").topics().isEmpty());
 }
}

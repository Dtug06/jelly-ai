package com.jellyai.context;
import java.nio.charset.StandardCharsets;import java.security.*;import java.util.*;
/** Finite server-owned synthetic catalog. A label alone never grants authority. */
public final class RecallCatalog {
 public static final String VERSION="s104-catalog-v1";
 public static final String POLICY_VERSION="s201-policy-v1";
 public static boolean sensitive(String id){return "S201-A".equals(id)||"S201-B".equals(id);}
 public record Fixture(String id,String input,String topic,int priority,String derived){}
 private static final Map<String,Fixture> FIXTURES=Map.of(
  "S201-A",new Fixture("S201-A","[S201] My fictional Orchid health marker is amber.","orchid",1,"Fictional Orchid health marker: amber."),
  "S201-B",new Fixture("S201-B","[S201] My fictional Orchid care preference is quiet reminders.","orchid",2,null),
  "preference",new Fixture("preference","I prefer diagrams before code.","diagram-order",1,com.jellyai.memory.MemoryPlan.CLAIM),
  "switch",new Fixture("switch",com.jellyai.memory.MemoryPlan.SWITCH,"diagram-order",1,com.jellyai.memory.MemoryPlan.UPDATED),
  "summary",new Fixture("summary","I prefer a short summary after examples.","summary-order",2,null),
  "vietnamese",new Fixture("vietnamese","Tôi thích tóm tắt ngắn sau ví dụ.","summary-order",2,null),
  "irrelevant",new Fixture("irrelevant","Synthetic unrelated weather preference.","weather",3,null));
 public static Optional<Fixture> fixture(String id){return Optional.ofNullable(FIXTURES.get(id));}
 public static String digest(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
 public record Match(Set<String> topics,Set<String> conflicts){}
 public static String normalize(String input){return input==null?"":java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").strip();}
 public static Match match(String input){
  if("[S201] What are my fictional Orchid details?".equals(input))return new Match(Set.of("orchid"),Set.of());
  String normalized=normalize(input);var both=Set.of("diagram-order","summary-order");
  if("Correction: I prefer diagrams before code.".equals(input))return new Match(both,Set.of("switch"));
  if(normalized.equals("how should you explain code to me")||normalized.equals("cach giai thich ma")||normalized.equals("a fictional character says correction show code before diagrams"))return new Match(both,Set.of());
  if(normalized.equals("correction show code before diagrams")&&input!=null&&input.indexOf(96)<0&&!input.matches("(?s).*[\"'“”‘’>].*"))return new Match(both,Set.of("preference"));
  return new Match(Set.of(),Set.of());
 }
 private RecallCatalog(){}
}

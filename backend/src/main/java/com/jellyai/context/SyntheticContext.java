package com.jellyai.context;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Builds only approved mandatory identity, trusted time and current input. */
@Service
public class SyntheticContext {
 public record Envelope(String serialized,int units,String identityVersion,String identityHash){}
 public static final String VERSION="jelly-canon-v1";
 public static final String HASH="a1cbcbfe9d321bf892925e34d0b6d4c86c209b415315fcde3772eca4cd80f5f7";
 private static final DateTimeFormatter UTC=DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
 private static final DateTimeFormatter LOCAL=DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx");
 private final Clock clock;
 private final String canon;
 private final JsonMapper json=JsonMapper.builder().build();
 public SyntheticContext(Clock clock){
  this.clock=clock;
  try(var stream=SyntheticContext.class.getResourceAsStream("/identity/jelly-canon-v1.txt")){
   if(stream==null)throw new IllegalStateException("Approved identity unavailable");
   var bytes=stream.readAllBytes();
   if(!HASH.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))throw new IllegalStateException("Approved identity mismatch");
   canon=new String(bytes,StandardCharsets.UTF_8);
  }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException("Approved identity unavailable",e);}
 }
 public Envelope assemble(String text,String timezone,String locale){
  validateInput(text);
  var now=clock.instant();var local=now.atZone(ZoneId.of(timezone));
  var identity=new LinkedHashMap<String,Object>();identity.put("version",VERSION);identity.put("text",canon);
  var runtime=new LinkedHashMap<String,Object>();runtime.put("utcNow",UTC.format(now));runtime.put("localDateTime",LOCAL.format(local));runtime.put("timezone",timezone);runtime.put("weekday",local.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH));runtime.put("locale",locale);
  var input=new LinkedHashMap<String,Object>();input.put("text",text);
  var envelope=new LinkedHashMap<String,Object>();envelope.put("identity",identity);envelope.put("runtime",runtime);envelope.put("input",input);
  String serialized=json.writeValueAsString(envelope);int units=serialized.getBytes(StandardCharsets.UTF_8).length;
  if(units>12000)throw new IllegalArgumentException("Synthetic input budget exceeded");
  return new Envelope(serialized,units,VERSION,HASH);
 }
 public static void validateInput(String text){
  if(text==null||text.isEmpty())throw new IllegalArgumentException("Invalid input");
  boolean nonblank=false;int points=0;
  for(int i=0;i<text.length();){
   char ch=text.charAt(i);if(ch==0||Character.isLowSurrogate(ch)||(Character.isHighSurrogate(ch)&&(i+1==text.length()||!Character.isLowSurrogate(text.charAt(i+1)))))throw new IllegalArgumentException("Invalid input");
   int cp=text.codePointAt(i);i+=Character.charCount(cp);points++;
   if(!(cp==0x85||Character.isWhitespace(cp)||Character.isSpaceChar(cp)))nonblank=true;
  }
  if(!nonblank||points>8000)throw new IllegalArgumentException("Invalid input");
 }
}

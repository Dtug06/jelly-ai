package com.jellyai.memory;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
/** Explicit server-owned binding. Text alone and caller labels never authorize synthesis. */
@Component
public final class SyntheticMemoryFixtures {
 public record Fixture(UUID owner,UUID source,String id,String input,boolean permitsClaim,boolean excluded){}
 private final Map<UUID,Fixture> fixtures;
 private final java.nio.file.Path bindingFile;
 public SyntheticMemoryFixtures(@Value("${jelly.memory.fixture-bindings:}") String bindings){
  String value=Objects.requireNonNull(bindings).strip();
  if(value.startsWith("@")){
   bindingFile=java.nio.file.Path.of(value.substring(1));
   if(!bindingFile.isAbsolute())throw new IllegalArgumentException("Memory fixture registry requires a server-owned absolute path");
   fixtures=readBindings(bindingFile);
  }else{bindingFile=null;fixtures=parse(value);}
 }
 private static Map<UUID,Fixture> readBindings(java.nio.file.Path file){
  if(!java.nio.file.Files.isRegularFile(file))throw new IllegalArgumentException("Memory fixture registry unavailable");
  try(var input=java.nio.file.Files.newInputStream(file)){
   byte[] bytes=input.readNBytes(4097);
   if(bytes.length>4096)throw new IllegalArgumentException("Memory fixture registry exceeds bound");
   return parse(new String(bytes,java.nio.charset.StandardCharsets.UTF_8).strip());
  }catch(java.io.IOException failure){throw new IllegalArgumentException("Memory fixture registry unavailable");}
 }
 private static Map<UUID,Fixture> parse(String bindings){
  var entries=new HashMap<UUID,Fixture>();
  if(!bindings.isBlank())for(String binding:bindings.split(",")){
   var parts=binding.split(":");if(parts.length!=3)throw new IllegalArgumentException("Invalid Memory fixture binding");
   UUID owner=UUID.fromString(parts[0]),source=UUID.fromString(parts[1]);
   Fixture fixture=switch(parts[2]){
    case "preference"->new Fixture(owner,source,parts[2],"I prefer diagrams before code.",true,false);
    case "tutorial-order"->new Fixture(owner,source,parts[2],MemoryPlan.TUTORIAL,false,false);
    case "switch"->new Fixture(owner,source,parts[2],MemoryPlan.SWITCH,true,false);
    case "quoted-switch"->new Fixture(owner,source,parts[2],MemoryPlan.QUOTED_SWITCH,false,false);
    case "quote"->new Fixture(owner,source,parts[2],"A fictional character says: I prefer diagrams before code.",false,false);
    case "correction"->new Fixture(owner,source,parts[2],"Correction: I prefer diagrams before code.",true,false);
    case "sensitive","uncertain","secret"->new Fixture(owner,source,parts[2],"",false,true);
    default->throw new IllegalArgumentException("Unknown Memory fixture binding");
   };
   if(entries.putIfAbsent(source,fixture)!=null)throw new IllegalArgumentException("Duplicate Memory fixture binding");
  }
  return Map.copyOf(entries);
 }
 public Optional<Fixture> find(UUID owner,UUID source){
  var current=bindingFile==null?fixtures:readBindings(bindingFile);
  return Optional.ofNullable(current.get(source)).filter(f->f.owner().equals(owner));
 }
}

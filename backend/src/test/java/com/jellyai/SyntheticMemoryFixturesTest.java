package com.jellyai;
import com.jellyai.memory.SyntheticMemoryFixtures;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
class SyntheticMemoryFixturesTest {
 @TempDir Path directory;
 @Test void reloadsOnlyEnvironmentOwnedBoundedFixtureBindings()throws Exception{
  var file=directory.resolve("synthetic-bindings.txt");Files.writeString(file,"");var owner=UUID.randomUUID();var source=UUID.randomUUID();
  var registry=assertDoesNotThrow(()->new SyntheticMemoryFixtures("@"+file.toAbsolutePath()),"Server-owned file binds a committed source after ordinary HTTP allocation");assertTrue(registry.find(owner,source).isEmpty());
  Files.writeString(file,owner+":"+source+":preference\n");assertEquals("I prefer diagrams before code.",registry.find(owner,source).orElseThrow().input());assertTrue(registry.find(UUID.randomUUID(),source).isEmpty());assertTrue(registry.find(owner,UUID.randomUUID()).isEmpty());
  Files.writeString(file,owner+":"+source+":sensitive");assertTrue(registry.find(owner,source).orElseThrow().excluded());
  Files.writeString(file,owner+":"+source+":not-approved");assertThrows(IllegalArgumentException.class,()->registry.find(owner,source));
  Files.writeString(file,"x".repeat(4097));assertThrows(IllegalArgumentException.class,()->registry.find(owner,source));
  Files.writeString(file,"");assertTrue(registry.find(owner,source).isEmpty());Files.delete(file);assertThrows(IllegalArgumentException.class,()->registry.find(owner,source));
 }
}

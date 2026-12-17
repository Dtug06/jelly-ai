package com.jellyai;

import com.jellyai.conversation.ConversationStore;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat")
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
class ConversationApi {
 private final ConversationStore store;
 private final com.jellyai.conversation.AttemptLifecycle lifecycle;
 ConversationApi(ConversationStore store,com.jellyai.conversation.AttemptLifecycle lifecycle){this.store=store;this.lifecycle=lifecycle;}
 @PostMapping("/turns")
 ResponseEntity<ConversationStore.Receipt> send(Authentication authentication,@RequestBody Map<String,Object> body){
  if(body==null||!body.keySet().equals(Set.of("clientMessageId","text"))||!(body.get("text") instanceof String text)||!(body.get("clientMessageId") instanceof String client))throw new IllegalArgumentException("Invalid request");
  UUID operation=uuid(client);
  var accepted=store.accept((UUID)authentication.getPrincipal(),operation,text);
  return ResponseEntity.status(accepted.created()?201:200).header("Cache-Control","no-store").body(accepted.receipt());
 }
 @GetMapping("/attempts/{id}")
 ResponseEntity<ConversationStore.Snapshot> snapshot(Authentication authentication,@PathVariable String id){
  UUID attempt=uuid(id);
  return ResponseEntity.ok().header("Cache-Control","no-store").body(store.snapshot((UUID)authentication.getPrincipal(),attempt));
 }
 @PostMapping("/attempts/{id}/cancel")
 ResponseEntity<ConversationStore.Snapshot> cancel(Authentication authentication,@PathVariable String id,@RequestBody(required=false) Map<String,Object> body){
  UUID attempt=uuid(id);if(body!=null&&!body.isEmpty())throw new IllegalArgumentException("Invalid request");
  UUID owner=(UUID)authentication.getPrincipal();lifecycle.cancel(owner,attempt);
  return ResponseEntity.ok().header("Cache-Control","no-store").body(store.snapshot(owner,attempt));
 }
 @PostMapping("/turns/{id}/retry")
 ResponseEntity<ConversationStore.Receipt> retry(Authentication authentication,@PathVariable String id,@RequestBody Map<String,Object> body){
  UUID turn=uuid(id);
  if(body==null||!body.keySet().equals(Set.of("retryRequestId"))||!(body.get("retryRequestId") instanceof String key))throw new IllegalArgumentException("Invalid request");
  var accepted=store.retry((UUID)authentication.getPrincipal(),turn,uuid(key));
  return ResponseEntity.status(accepted.created()?201:200).header("Cache-Control","no-store").body(accepted.receipt());
 }
 static UUID uuid(String input){
  if(input==null||!input.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException("Invalid identifier");
  return UUID.fromString(input);
 }
}

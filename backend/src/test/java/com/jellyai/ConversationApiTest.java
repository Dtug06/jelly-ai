package com.jellyai;
import com.jellyai.conversation.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class ConversationApiTest {
 ConversationStore store;AttemptLifecycle lifecycle;MockMvc mvc;UUID owner=UUID.randomUUID(),operation=UUID.randomUUID(),turn=UUID.randomUUID(),message=UUID.randomUUID(),attempt=UUID.randomUUID();
 java.security.Principal principal=UsernamePasswordAuthenticationToken.authenticated(owner,null,List.of());
 @BeforeEach void setup(){store=mock(ConversationStore.class);lifecycle=mock(AttemptLifecycle.class);mvc=MockMvcBuilders.standaloneSetup(new ConversationApi(store,lifecycle)).setControllerAdvice(new ApiErrors()).build();}
 String body(String text){return tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(Map.of("clientMessageId",operation.toString(),"text",text));}
 ConversationStore.Receipt receipt(){return new ConversationStore.Receipt(turn,message,attempt,"QUEUED","/api/v1/chat/attempts/"+attempt);}
 @Test void newSendAndReplayUseExactReceiptAndPrincipalOwner() throws Exception {
  when(store.accept(owner,operation,"  exact\n")).thenReturn(new ConversationStore.Accepted(receipt(),true),new ConversationStore.Accepted(receipt(),false));
  var first=mvc.perform(post("/api/v1/chat/turns").principal(principal).contentType(MediaType.APPLICATION_JSON).content(body("  exact\n"))).andExpect(status().isCreated()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.turnId").value(turn.toString())).andExpect(jsonPath("$.userMessageId").value(message.toString())).andExpect(jsonPath("$.attemptId").value(attempt.toString())).andExpect(jsonPath("$.statusUrl").value("/api/v1/chat/attempts/"+attempt)).andReturn();
  var decoded=tools.jackson.databind.json.JsonMapper.builder().build().readValue(first.getResponse().getContentAsString(),Map.class);assertEquals(Set.of("turnId","userMessageId","attemptId","status","statusUrl"),decoded.keySet());
  mvc.perform(post("/api/v1/chat/turns").principal(principal).contentType(MediaType.APPLICATION_JSON).content(body("  exact\n"))).andExpect(status().isOk());verify(store,times(2)).accept(owner,operation,"  exact\n");
 }
 @Test void invalidShapeIsRejectedBeforeUseCase() throws Exception {
  for(String invalid:List.of("{}","null","[]","{\"clientMessageId\":\"1-1-1-1-1\",\"text\":\"a\"}","{\"clientMessageId\":\""+operation+"\",\"text\":null}","{\"clientMessageId\":\""+operation+"\",\"text\":\"a\",\"owner\":\"foreign\"}","{not-json")) {
   mvc.perform(post("/api/v1/chat/turns").principal(principal).contentType(MediaType.APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT")).andExpect(header().string("Cache-Control","no-store"));
  }verifyNoInteractions(store);
 }
 @Test void typedConflictRetainsSpecificHandlerAndCanonicalEnvelope() throws Exception {
  when(store.accept(owner,operation," ")).thenThrow(new ConversationFault(409,"IDEMPOTENCY_CONFLICT"));
  var response=mvc.perform(post("/api/v1/chat/turns").principal(principal).contentType(MediaType.APPLICATION_JSON).content(body(" "))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT")).andExpect(jsonPath("$.retryable").value(false)).andExpect(jsonPath("$.requestId").isNotEmpty()).andExpect(header().string("Cache-Control","no-store")).andReturn();
  var decoded=tools.jackson.databind.json.JsonMapper.builder().build().readValue(response.getResponse().getContentAsString(),Map.class);assertEquals(Set.of("code","message","requestId","retryable"),decoded.keySet());
 }
 @Test void jsonEscapingIsDecodedBeforeExactReplayComparison() throws Exception {
  when(store.accept(owner,operation,"a")).thenReturn(new ConversationStore.Accepted(receipt(),false));
  mvc.perform(post("/api/v1/chat/turns").principal(principal).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"\\u0061\",\"clientMessageId\":\""+operation+"\"}")).andExpect(status().isOk());verify(store).accept(owner,operation,"a");
 }

 @Test void attemptSnapshotUsesExactApprovedWireShapeAndOnlyObserves() throws Exception {
  var mapper=tools.jackson.databind.json.JsonMapper.builder().build();
  for(String state:List.of("QUEUED","RUNNING","CANCELLED","FAILED","COMPLETED")) {
   var answer=state.equals("COMPLETED")?new ConversationStore.MessageView(message,"synthetic committed",java.time.Instant.parse("2026-12-16T12:00:01Z")):null;
   var error=state.equals("FAILED")?new ConversationStore.AttemptError("BUDGET_EXCEEDED",false):null;
   when(store.snapshot(owner,attempt)).thenReturn(new ConversationStore.Snapshot(attempt,turn,state,answer,error,List.of()));
   var response=mvc.perform(get("/api/v1/chat/attempts/"+attempt).principal(principal)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andReturn();
   var body=mapper.readValue(response.getResponse().getContentAsString(),Map.class);assertEquals(Set.of("attemptId","turnId","status","message","error","sources"),body.keySet());assertEquals(List.of(),body.get("sources"));
   if(answer==null)assertNull(body.get("message"));else assertEquals(Set.of("id","text","createdAt"),((Map<?,?>)body.get("message")).keySet());
   if(error==null)assertNull(body.get("error"));else assertEquals(Set.of("code","retryable"),((Map<?,?>)body.get("error")).keySet());
  }
  verify(store,times(5)).snapshot(owner,attempt);verifyNoMoreInteractions(store);
 }
 @Test void attemptFormatDenialPrecedesLookupAndForeignLookupIs404() throws Exception {
  mvc.perform(get("/api/v1/chat/attempts/invalid").principal(principal)).andExpect(status().isBadRequest());verifyNoInteractions(store);
  when(store.snapshot(owner,attempt)).thenThrow(new ConversationFault(404,"NOT_FOUND"));
  mvc.perform(get("/api/v1/chat/attempts/"+attempt).principal(principal)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
 }

 @Test void cancelReturnsPersistedTerminalWinnerAndRepeatsWithoutOptimisticStatus() throws Exception {
  var cancelled=new ConversationStore.Snapshot(attempt,turn,"CANCELLED",null,null,List.of());
  var completed=new ConversationStore.Snapshot(attempt,turn,"COMPLETED",new ConversationStore.MessageView(message,"committed winner",java.time.Instant.parse("2026-12-16T12:00:01Z")),null,List.of());
  when(store.snapshot(owner,attempt)).thenReturn(cancelled,completed);
  mvc.perform(post("/api/v1/chat/attempts/"+attempt+"/cancel").principal(principal)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(header().string("Cache-Control","no-store"));
  mvc.perform(post("/api/v1/chat/attempts/"+attempt+"/cancel").principal(principal).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED")).andExpect(jsonPath("$.message.text").value("committed winner"));
  var order=inOrder(lifecycle,store);order.verify(lifecycle).cancel(owner,attempt);order.verify(store).snapshot(owner,attempt);order.verify(lifecycle).cancel(owner,attempt);order.verify(store).snapshot(owner,attempt);
 }
 @Test void cancelRejectsFormatAndUnknownBodyBeforeTargetLookup() throws Exception {
  mvc.perform(post("/api/v1/chat/attempts/invalid/cancel").principal(principal)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/chat/attempts/"+attempt+"/cancel").principal(principal).contentType(MediaType.APPLICATION_JSON).content("{\"owner\":\"foreign\"}")).andExpect(status().isBadRequest());
  verifyNoInteractions(lifecycle,store);
 }

 @Test void retryUses201Or200ExactReceiptAndOriginalUserMessage() throws Exception {
  when(store.retry(owner,turn,operation)).thenReturn(new ConversationStore.Accepted(receipt(),true),new ConversationStore.Accepted(receipt(),false));
  String body="{\"retryRequestId\":\""+operation+"\"}";
  var response=mvc.perform(post("/api/v1/chat/turns/"+turn+"/retry").principal(principal).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andExpect(jsonPath("$.userMessageId").value(message.toString())).andExpect(header().string("Cache-Control","no-store")).andReturn();
  var fields=tools.jackson.databind.json.JsonMapper.builder().build().readValue(response.getResponse().getContentAsString(),Map.class);assertEquals(Set.of("turnId","userMessageId","attemptId","status","statusUrl"),fields.keySet());
  mvc.perform(post("/api/v1/chat/turns/"+turn+"/retry").principal(principal).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());verify(store,times(2)).retry(owner,turn,operation);verifyNoMoreInteractions(store);
 }
 @Test void retryFormatPrecedesTargetAndStateRetainsCanonicalError() throws Exception {
  mvc.perform(post("/api/v1/chat/turns/"+turn+"/retry").principal(principal).contentType(MediaType.APPLICATION_JSON).content("{\"retryRequestId\":\"invalid\"}")).andExpect(status().isBadRequest());verifyNoInteractions(store);
  when(store.retry(owner,turn,operation)).thenThrow(new ConversationFault(409,"INVALID_STATE"));
  mvc.perform(post("/api/v1/chat/turns/"+turn+"/retry").principal(principal).contentType(MediaType.APPLICATION_JSON).content("{\"retryRequestId\":\""+operation+"\"}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE")).andExpect(jsonPath("$.requestId").isNotEmpty()).andExpect(jsonPath("$.retryable").value(false));
 }
}

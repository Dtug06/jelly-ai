package com.jellyai.conversation;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
/** Purpose-specific USER body boundary; Evidence authorizes metadata before calling. */
public final class ConversationBodies {
 private final JdbcClient jdbc;
 public ConversationBodies(JdbcClient jdbc){this.jdbc=jdbc;}
 public Optional<String> synthesisUser(UUID owner,UUID message){
  if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Authorized source transaction required");
  return jdbc.sql("SELECT content FROM message WHERE owner=? AND id=? AND role='USER' AND octet_length(content)<=8000")
   .params(owner,message).query(String.class).optional();
 }
 public Optional<String> recallUser(UUID owner,UUID message){
  if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Authorized recall transaction required");
  return jdbc.sql("SELECT content FROM message WHERE owner=? AND id=? AND role='USER' AND octet_length(content)<=8000").params(owner,message).query(String.class).optional();
 }}

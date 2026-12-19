package com.jellyai.account;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Account-owned settings snapshot; callers coordinate the application transaction. */
@Service
public class OwnerPolicies {
 public record Policy(String timezone,String locale,boolean autoEnabled,boolean recallEnabled,long epoch){}
 private final JdbcClient jdbc;
 public OwnerPolicies(JdbcClient jdbc){this.jdbc=jdbc;}
 public record Flags(boolean autoEnabled,boolean recallEnabled,long version){}
 public Optional<Flags> flags(UUID owner){
  return jdbc.sql("""
    SELECT s.auto_enabled,s.recall_enabled,s.version FROM settings s
    JOIN account a ON a.id=s.owner WHERE s.owner=? AND a.status='ACTIVE'
    """).param(owner).query((r,n)->new Flags(r.getBoolean(1),r.getBoolean(2),r.getLong(3))).optional();
 }
 public boolean retryBlocked(UUID owner, UUID source){
  return jdbc.sql("SELECT retry_blocked FROM durable_memory_consent WHERE owner=? AND source_id=?")
          .params(owner,source).query(Boolean.class).optional().orElse(false);
 }
 public Optional<Policy> read(UUID owner){
  return jdbc.sql("SELECT s.timezone,s.locale,s.auto_enabled,s.recall_enabled,s.epoch FROM settings s JOIN account a ON a.id=s.owner WHERE s.owner=? AND a.status='ACTIVE'")
   .param(owner).query((rs,row)->new Policy(rs.getString(1),rs.getString(2),rs.getBoolean(3),rs.getBoolean(4),rs.getLong(5))).optional();
 }
 public Optional<Policy> lock(UUID owner){
  if(!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly())throw new IllegalStateException("Policy lock requires writable application transaction");
  return jdbc.sql("SELECT s.timezone,s.locale,s.auto_enabled,s.recall_enabled,s.epoch FROM settings s JOIN account a ON a.id=s.owner WHERE s.owner=? AND a.status='ACTIVE' FOR UPDATE OF s")
   .param(owner).query((rs,row)->new Policy(rs.getString(1),rs.getString(2),rs.getBoolean(3),rs.getBoolean(4),rs.getLong(5))).optional();
 }
}

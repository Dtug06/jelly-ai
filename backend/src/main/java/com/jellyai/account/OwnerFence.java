package com.jellyai.account;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
/** Single-instance, reentrant serialization before SQL locks; never wait on a model here. */
@Component
public final class OwnerFence {
 private final ConcurrentHashMap<UUID,ReentrantLock> locks=new ConcurrentHashMap<>();
 private final java.util.Set<UUID> pending=ConcurrentHashMap.newKeySet();
 private volatile boolean recovering;
 private volatile PrivacyRecovery recovery;
 void attach(PrivacyRecovery service){ recovery=service; }
 PrivacyRecovery recovery(){return recovery;}
 private volatile Runnable freshness=()->{};
 void watch(Runnable verifier){freshness=verifier;}
 void verifyOutside(){
  if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
    ||locks.values().stream().anyMatch(ReentrantLock::isHeldByCurrentThread))
   throw new IllegalStateException("Journal access under lock");
  freshness.run();
 }
 void startup(){recovering=true;}
 void verified(){pending.clear();recovering=false;}
 void requireVerified(){if(recovering)throw new IllegalStateException("FRESHNESS_UNVERIFIED");}
 void arm(UUID owner){pending.add(owner);}
 void clear(UUID owner){pending.remove(owner);}
 public void requireOpen(UUID owner){
  if(recovering||pending.contains(owner))throw new IllegalStateException("MANIFEST_PENDING");
 }
 public <T>T withOwner(UUID owner,Supplier<T> action){
  requireOpen(owner);
  var existing=locks.get(owner);
  if(existing==null||!existing.isHeldByCurrentThread())verifyOutside();
  return internal(owner,()->{requireOpen(owner);return action.get();});
 }
 <T>T internal(UUID owner,Supplier<T> action){
  if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Acquire owner fence before transaction");
  var lock=locks.computeIfAbsent(owner,key->new ReentrantLock());lock.lock();try{return action.get();}finally{lock.unlock();}
 }
}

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
 public <T>T withOwner(UUID owner,Supplier<T> action){
  if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Acquire owner fence before transaction");
  var lock=locks.computeIfAbsent(owner,key->new ReentrantLock());lock.lock();try{return action.get();}finally{lock.unlock();}
 }
}

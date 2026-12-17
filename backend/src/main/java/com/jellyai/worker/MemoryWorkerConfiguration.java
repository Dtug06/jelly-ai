package com.jellyai.worker;
import com.jellyai.memory.MemoryEngine;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.*;
/** Explicit synthetic profile with a separate bounded slot; never waits on the shared scheduler. */
@Configuration(proxyBeanMethods=false)
@Profile("synthetic-memory & !provision-owner")
@EnableScheduling
public class MemoryWorkerConfiguration {
 @Bean(destroyMethod="shutdownNow") ExecutorService memoryExecutor(){return Executors.newSingleThreadExecutor(Thread.ofVirtual().name("memory-worker-",0).factory());}
 @Bean ScheduledMemory memoryScheduledWorker(MemoryEngine engine,@org.springframework.beans.factory.annotation.Qualifier("memoryExecutor") ExecutorService executor){return new ScheduledMemory(engine,executor);}
 public static final class ScheduledMemory {
  private final MemoryEngine engine;private final ExecutorService executor;private final AtomicBoolean inFlight=new AtomicBoolean();
  ScheduledMemory(MemoryEngine engine,ExecutorService executor){this.engine=engine;this.executor=executor;}
  @Scheduled(initialDelay=0,fixedDelay=30000) public void tick(){
   if(!inFlight.compareAndSet(false,true))return;
   try{executor.execute(()->{try{engine.tick();}finally{inFlight.set(false);}});}catch(RejectedExecutionException stopped){inFlight.set(false);throw stopped;}
  }
 }
}

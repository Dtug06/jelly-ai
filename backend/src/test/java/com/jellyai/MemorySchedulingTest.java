package com.jellyai;
import com.jellyai.memory.MemoryEngine;
import com.jellyai.worker.MemoryWorkerConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class MemorySchedulingTest {
 static class Pulse {
  volatile java.util.concurrent.CountDownLatch next=new java.util.concurrent.CountDownLatch(1);
  @org.springframework.scheduling.annotation.Scheduled(initialDelay=10,fixedDelay=10) public void tick(){next.countDown();}
 }
 @Test void syntheticProfileStartsOneScheduledMemoryWorker(){
  try(var context=new AnnotationConfigApplicationContext()){
   var engine=mock(MemoryEngine.class);context.getEnvironment().setActiveProfiles("synthetic-memory");context.registerBean(MemoryEngine.class,()->engine);context.register(MemoryWorkerConfiguration.class);context.refresh();
   verify(engine,timeout(2000)).tick();var tasks=context.getBean(org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor.class);assertEquals(1,tasks.getScheduledTasks().size());
  }
 }
 @Test void provisioningNeverStartsMemoryEvenWithSyntheticProfile(){
  try(var context=new AnnotationConfigApplicationContext()){
   var engine=mock(MemoryEngine.class);context.getEnvironment().setActiveProfiles("synthetic-memory","provision-owner");context.registerBean(MemoryEngine.class,()->engine);context.register(MemoryWorkerConfiguration.class);context.refresh();assertTrue(context.getBeansOfType(MemoryWorkerConfiguration.class).isEmpty());verifyNoInteractions(engine);
  }
 }
 @Test void memoryWaitDoesNotBlockIndependentScheduledWork()throws Exception{
  var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
  try(var context=new AnnotationConfigApplicationContext()){
   var engine=mock(MemoryEngine.class);doAnswer(call->{entered.countDown();release.await(5,java.util.concurrent.TimeUnit.SECONDS);return null;}).when(engine).tick();
   context.getEnvironment().setActiveProfiles("synthetic-memory");context.registerBean(MemoryEngine.class,()->engine);context.register(MemoryWorkerConfiguration.class,Pulse.class);context.refresh();
   try{assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS));var pulse=context.getBean(Pulse.class);pulse.next=new java.util.concurrent.CountDownLatch(1);assertTrue(pulse.next.await(500,java.util.concurrent.TimeUnit.MILLISECONDS),"Memory result wait must release the shared Conversation scheduler");}finally{release.countDown();}
  }
 }
}

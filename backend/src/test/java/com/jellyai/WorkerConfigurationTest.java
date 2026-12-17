package com.jellyai;

import com.jellyai.conversation.*;
import com.jellyai.gateway.ModelGateway;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class WorkerConfigurationTest {
    @Test void webConfigurationStartsScheduledConversationWorker() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(AttemptLifecycle.class, () -> mock(AttemptLifecycle.class));
            context.registerBean(ModelGateway.class, () -> mock(ModelGateway.class));
            context.scan("com.jellyai.worker");
            context.refresh();
            assertEquals(1,context.getBeansOfType(ConversationWorker.class).size());
            var tasks=context.getBean(org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor.class);
            assertEquals(2,tasks.getScheduledTasks().size());
        }
    }
}
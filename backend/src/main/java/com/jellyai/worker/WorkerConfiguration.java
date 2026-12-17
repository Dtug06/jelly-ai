package com.jellyai.worker;

import com.jellyai.conversation.AttemptLifecycle;
import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@Profile("!provision-owner")
@EnableScheduling
class WorkerConfiguration {
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService conversationExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    ConversationWorker conversationWorker(AttemptLifecycle lifecycle, ModelGateway gateway,
            @Qualifier("conversationExecutor") ExecutorService executor) {
        return new ConversationWorker(lifecycle, gateway, executor);
    }
}

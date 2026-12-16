package com.jellyai;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class JellyAiApplication {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("provision-owner")) {
            var app = new SpringApplication(JellyAiApplication.class);
            app.setWebApplicationType(WebApplicationType.NONE);
            app.setAdditionalProfiles("provision-owner");
            try (var context = app.run()) {
                context.getBean(OwnerProvisioning.class).provision(
                        System.getenv("JELLY_OWNER_USERNAME"),
                        System.getenv("JELLY_OWNER_DISPLAY_NAME"),
                        System.getenv("JELLY_OWNER_PASSWORD"));
                System.out.println("Owner provisioning verified");
            } catch (RuntimeException failure) {
                System.err.println("Owner provisioning failed; verify configuration and persisted owner state.");
                System.exit(1);
            }
            return;
        }
        SpringApplication.run(JellyAiApplication.class, args);
    }
}

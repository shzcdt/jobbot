package io.github.shzcdt.jobbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class JobBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(JobBotApplication.class, args);
    }
}

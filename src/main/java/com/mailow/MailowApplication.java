package com.mailow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MailowApplication {

    public static void main(String[] args) {
        SpringApplication.run(MailowApplication.class, args);
    }
}

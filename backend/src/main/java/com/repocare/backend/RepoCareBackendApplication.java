package com.repocare.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RepoCareBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(RepoCareBackendApplication.class, args);
    }
}

package com.faisal.ragapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class RagApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(RagApiApplication.class, args);
    }
}

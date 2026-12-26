package com.goldenlink;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GoldenLinkApplication {
    public static void main(String[] args) {
        SpringApplication.run(GoldenLinkApplication.class, args);
    }
}

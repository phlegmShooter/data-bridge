package com.data.bridge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class DataBridgeApp {

    public static void main(String[] args) {
        // Run as a background headless service
        SpringApplication app = new SpringApplication(DataBridgeApp.class);
        // app.setHeadless(true);
        app.run(args);
    }
}

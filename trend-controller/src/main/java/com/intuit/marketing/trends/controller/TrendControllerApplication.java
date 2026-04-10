package com.intuit.marketing.trends.controller;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = {
        "com.intuit.marketing.trends.controller",
        "com.intuit.marketing.trends.common"
})
public class TrendControllerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrendControllerApplication.class, args);
    }
}

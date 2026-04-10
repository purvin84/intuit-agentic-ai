package com.intuit.marketing.trends.insights;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableCaching
@ComponentScan(basePackages = {
        "com.intuit.marketing.trends.insights",
        "com.intuit.marketing.trends.common"
})
public class TrendInsightsApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrendInsightsApplication.class, args);
    }
}

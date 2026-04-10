package com.intuit.marketing.trends.common.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intuit.marketing.trends.common.model.CrawlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.io.IOException;

@Slf4j
@Service
@RequiredArgsConstructor
public class SqsService {

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;

    @Value("${sqs.queue.crawljob:trend-crawl-jobs}")
    private String crawlJobQueueUrl;

    public void sendCrawlJob(CrawlJob crawlJob) {
        try {
            String messageBody = objectMapper.writeValueAsString(crawlJob);

            sqsClient.sendMessage(SendMessageRequest.builder()
                    .queueUrl(crawlJobQueueUrl)
                    .messageBody(messageBody)
                    .build());

            log.info("Sent crawl job {} to SQS queue", crawlJob.getJobId());
        } catch (IOException e) {
            log.error("Failed to serialize crawl job", e);
            throw new RuntimeException("Failed to send crawl job to SQS", e);
        }
    }

    public CrawlJob parseCrawlJob(String messageBody) {
        try {
            return objectMapper.readValue(messageBody, CrawlJob.class);
        } catch (IOException e) {
            log.error("Failed to deserialize crawl job", e);
            throw new RuntimeException("Failed to parse crawl job from SQS message", e);
        }
    }
}

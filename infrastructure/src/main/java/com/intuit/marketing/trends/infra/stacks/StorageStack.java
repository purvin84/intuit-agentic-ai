package com.intuit.marketing.trends.infra.stacks;

import software.amazon.awscdk.RemovalPolicy;
import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.dynamodb.*;
import software.amazon.awscdk.services.s3.BlockPublicAccess;
import software.amazon.awscdk.services.s3.Bucket;
import software.amazon.awscdk.services.s3.BucketEncryption;
import software.amazon.awscdk.services.s3.LifecycleRule;
import software.amazon.awscdk.services.sqs.DeadLetterQueue;
import software.amazon.awscdk.services.sqs.Queue;
import software.constructs.Construct;

import java.time.Duration;
import java.util.List;

public class StorageStack extends Stack {

    private final Table sourceTable;
    private final Table trendTable;
    private final Bucket dataBucket;
    private final Bucket vectorBucket;
    private final Queue crawlJobQueue;
    private final Queue crawlJobDlq;

    public StorageStack(Construct scope, String id, StackProps props) {
        super(scope, id, props);

        // DynamoDB: Source configuration table
        this.sourceTable = Table.Builder.create(this, "TrendSources")
                .tableName("TrendSources")
                .partitionKey(Attribute.builder()
                        .name("endpoint")
                        .type(AttributeType.STRING)
                        .build())
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .pointInTimeRecovery(true)
                .removalPolicy(RemovalPolicy.RETAIN)
                .build();

        // DynamoDB: Trend topics table
        this.trendTable = Table.Builder.create(this, "TrendTopics")
                .tableName("TrendTopics")
                .partitionKey(Attribute.builder()
                        .name("topic")
                        .type(AttributeType.STRING)
                        .build())
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .pointInTimeRecovery(true)
                .removalPolicy(RemovalPolicy.RETAIN)
                .build();

        trendTable.addGlobalSecondaryIndex(GlobalSecondaryIndexProps.builder()
                .indexName("category-index")
                .partitionKey(Attribute.builder()
                        .name("category")
                        .type(AttributeType.STRING)
                        .build())
                .projectionType(ProjectionType.ALL)
                .build());

        // DynamoDB: Content deduplication table (MinHash signatures)
        Table.Builder.create(this, "CrawlContentDedup")
                .tableName("CrawlContentDedup")
                .partitionKey(Attribute.builder()
                        .name("contentHash")
                        .type(AttributeType.STRING)
                        .build())
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .timeToLiveAttribute("ttl")
                .removalPolicy(RemovalPolicy.DESTROY)
                .build();

        // S3: Raw markdown data bucket
        this.dataBucket = Bucket.Builder.create(this, "TrendDataBucket")
                .bucketName("trend-intelligence-data")
                .encryption(BucketEncryption.S3_MANAGED)
                .blockPublicAccess(BlockPublicAccess.BLOCK_ALL)
                .versioned(false)
                .lifecycleRules(List.of(LifecycleRule.builder()
                        .id("expire-old-data")
                        .expiration(software.amazon.awscdk.Duration.days(30))
                        .build()))
                .removalPolicy(RemovalPolicy.DESTROY)
                .autoDeleteObjects(true)
                .build();

        // S3: Vector embeddings bucket
        this.vectorBucket = Bucket.Builder.create(this, "TrendVectorBucket")
                .bucketName("trend-intelligence-vectors")
                .encryption(BucketEncryption.S3_MANAGED)
                .blockPublicAccess(BlockPublicAccess.BLOCK_ALL)
                .versioned(false)
                .lifecycleRules(List.of(LifecycleRule.builder()
                        .id("expire-old-vectors")
                        .expiration(software.amazon.awscdk.Duration.days(14))
                        .build()))
                .removalPolicy(RemovalPolicy.DESTROY)
                .autoDeleteObjects(true)
                .build();

        // SQS: Crawl job queue with DLQ
        this.crawlJobDlq = Queue.Builder.create(this, "CrawlJobDLQ")
                .queueName("trend-crawl-jobs-dlq")
                .retentionPeriod(software.amazon.awscdk.Duration.days(14))
                .build();

        this.crawlJobQueue = Queue.Builder.create(this, "CrawlJobQueue")
                .queueName("trend-crawl-jobs")
                .visibilityTimeout(software.amazon.awscdk.Duration.minutes(15))
                .retentionPeriod(software.amazon.awscdk.Duration.days(4))
                .deadLetterQueue(DeadLetterQueue.builder()
                        .maxReceiveCount(3)
                        .queue(crawlJobDlq)
                        .build())
                .build();
    }

    public Table getSourceTable() { return sourceTable; }
    public Table getTrendTable() { return trendTable; }
    public Bucket getDataBucket() { return dataBucket; }
    public Bucket getVectorBucket() { return vectorBucket; }
    public Queue getCrawlJobQueue() { return crawlJobQueue; }
    public Queue getCrawlJobDlq() { return crawlJobDlq; }
}

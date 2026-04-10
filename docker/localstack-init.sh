#!/bin/bash

# Create S3 buckets
awslocal s3 mb s3://trend-intelligence-data
awslocal s3 mb s3://trend-intelligence-vectors

# Create SQS queues
awslocal sqs create-queue --queue-name trend-crawl-jobs-dlq
awslocal sqs create-queue --queue-name trend-crawl-jobs \
  --attributes '{
    "RedrivePolicy": "{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:000000000000:trend-crawl-jobs-dlq\",\"maxReceiveCount\":\"3\"}",
    "VisibilityTimeout": "900"
  }'

echo "LocalStack initialization complete"

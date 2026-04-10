#!/usr/bin/env bash
# =============================================================================
# setup-aws.sh — Create AWS resources for Trend Intelligence Platform
#
# Prerequisites:
#   - AWS CLI v2 installed and configured (aws configure)
#   - Credentials with access to DynamoDB, S3, SQS
#   - Bedrock model access enabled for Nova Pro + Titan Text in us-east-1
#
# Usage:
#   chmod +x scripts/setup-aws.sh
#   ./scripts/setup-aws.sh
# =============================================================================
set -euo pipefail

REGION="${AWS_REGION:-us-east-1}"
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

DATA_BUCKET="trend-intelligence-data-${ACCOUNT_ID}"
VECTOR_BUCKET="trend-intelligence-vectors-${ACCOUNT_ID}"

echo "============================================"
echo " Trend Intelligence — AWS Resource Setup"
echo " Region:  $REGION"
echo " Account: $ACCOUNT_ID"
echo "============================================"

# ---------- DynamoDB Tables ----------

echo ""
echo "[1/6] Creating DynamoDB table: TrendSources..."
aws dynamodb create-table \
  --table-name TrendSources \
  --attribute-definitions \
    AttributeName=endpoint,AttributeType=S \
  --key-schema \
    AttributeName=endpoint,KeyType=HASH \
  --billing-mode PAY_PER_REQUEST \
  --region "$REGION" \
  2>/dev/null && echo "  -> Created." || echo "  -> Already exists (skipped)."

echo "[2/6] Creating DynamoDB table: TrendTopics..."
aws dynamodb create-table \
  --table-name TrendTopics \
  --attribute-definitions \
    AttributeName=topic,AttributeType=S \
    AttributeName=category,AttributeType=S \
  --key-schema \
    AttributeName=topic,KeyType=HASH \
  --global-secondary-indexes \
    '[{
      "IndexName": "category-index",
      "KeySchema": [{"AttributeName":"category","KeyType":"HASH"}],
      "Projection": {"ProjectionType":"ALL"}
    }]' \
  --billing-mode PAY_PER_REQUEST \
  --region "$REGION" \
  2>/dev/null && echo "  -> Created." || echo "  -> Already exists (skipped)."

echo "[3/7] Creating DynamoDB table: CrawlContentDedup..."
aws dynamodb create-table \
  --table-name CrawlContentDedup \
  --attribute-definitions \
    AttributeName=contentHash,AttributeType=S \
  --key-schema \
    AttributeName=contentHash,KeyType=HASH \
  --billing-mode PAY_PER_REQUEST \
  --region "$REGION" \
  2>/dev/null && echo "  -> Created." || echo "  -> Already exists (skipped)."

echo "  Enabling TTL (7-day expiry) on CrawlContentDedup..."
aws dynamodb update-time-to-live \
  --table-name CrawlContentDedup \
  --time-to-live-specification "Enabled=true, AttributeName=ttl" \
  --region "$REGION" \
  2>/dev/null && echo "  -> TTL enabled." || echo "  -> TTL already enabled (skipped)."

echo "  Waiting for tables to become ACTIVE..."
aws dynamodb wait table-exists --table-name TrendSources --region "$REGION"
aws dynamodb wait table-exists --table-name TrendTopics  --region "$REGION"
aws dynamodb wait table-exists --table-name CrawlContentDedup --region "$REGION"
echo "  -> Tables are ACTIVE."

# ---------- S3 Buckets ----------
# us-east-1 must NOT use --create-bucket-configuration; other regions require it.

echo ""
echo "[3/6] Creating S3 bucket: $DATA_BUCKET..."
if [ "$REGION" = "us-east-1" ]; then
  aws s3api create-bucket \
    --bucket "$DATA_BUCKET" \
    --region "$REGION" \
    && echo "  -> Created." \
    || echo "  -> Already exists (skipped)."
else
  aws s3api create-bucket \
    --bucket "$DATA_BUCKET" \
    --region "$REGION" \
    --create-bucket-configuration LocationConstraint="$REGION" \
    && echo "  -> Created." \
    || echo "  -> Already exists (skipped)."
fi

echo "[4/6] Creating S3 bucket: $VECTOR_BUCKET..."
if [ "$REGION" = "us-east-1" ]; then
  aws s3api create-bucket \
    --bucket "$VECTOR_BUCKET" \
    --region "$REGION" \
    && echo "  -> Created." \
    || echo "  -> Already exists (skipped)."
else
  aws s3api create-bucket \
    --bucket "$VECTOR_BUCKET" \
    --region "$REGION" \
    --create-bucket-configuration LocationConstraint="$REGION" \
    && echo "  -> Created." \
    || echo "  -> Already exists (skipped)."
fi

# Verify buckets exist
echo "  Verifying buckets..."
aws s3api head-bucket --bucket "$DATA_BUCKET"   --region "$REGION" && echo "  -> $DATA_BUCKET OK" || { echo "  ERROR: $DATA_BUCKET does not exist!"; exit 1; }
aws s3api head-bucket --bucket "$VECTOR_BUCKET" --region "$REGION" && echo "  -> $VECTOR_BUCKET OK" || { echo "  ERROR: $VECTOR_BUCKET does not exist!"; exit 1; }

# ---------- SQS Queues ----------

echo ""
echo "[5/6] Creating SQS dead-letter queue: trend-crawl-jobs-dlq..."
DLQ_URL=$(aws sqs create-queue \
  --queue-name trend-crawl-jobs-dlq \
  --region "$REGION" \
  --query 'QueueUrl' --output text 2>/dev/null) || true

DLQ_ARN=$(aws sqs get-queue-attributes \
  --queue-url "$DLQ_URL" \
  --attribute-names QueueArn \
  --region "$REGION" \
  --query 'Attributes.QueueArn' --output text)
echo "  -> DLQ ARN: $DLQ_ARN"

echo "[6/6] Creating SQS queue: trend-crawl-jobs..."
QUEUE_URL=$(aws sqs create-queue \
  --queue-name trend-crawl-jobs \
  --attributes '{
    "VisibilityTimeout": "900",
    "MessageRetentionPeriod": "345600",
    "RedrivePolicy": "{\"deadLetterTargetArn\":\"'"$DLQ_ARN"'\",\"maxReceiveCount\":\"3\"}"
  }' \
  --region "$REGION" \
  --query 'QueueUrl' --output text)
echo "  -> Queue URL: $QUEUE_URL"

# ---------- Write env file ----------

ENV_FILE="$(dirname "$0")/../.env.local"
cat > "$ENV_FILE" <<EOF
export AWS_REGION=$REGION
export S3_BUCKET_DATA=$DATA_BUCKET
export S3_BUCKET_VECTORS=$VECTOR_BUCKET
export SQS_CRAWLJOB_QUEUE_URL=$QUEUE_URL
EOF
echo ""
echo "Wrote $ENV_FILE"

# ---------- Summary ----------

echo ""
echo "============================================"
echo " Setup Complete!"
echo "============================================"
echo ""
echo "Resources created in $REGION:"
echo "  DynamoDB:  TrendSources, TrendTopics"
echo "  S3:        $DATA_BUCKET, $VECTOR_BUCKET"
echo "  SQS:       trend-crawl-jobs (DLQ: trend-crawl-jobs-dlq)"
echo ""
echo "Load env vars with:"
echo "  source .env.local"
echo ""
echo "Next step: ./scripts/seed-sources.sh"

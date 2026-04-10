#!/usr/bin/env bash
# =============================================================================
# teardown-aws.sh — Delete all AWS resources created by setup-aws.sh
#
# Usage:
#   chmod +x scripts/teardown-aws.sh
#   ./scripts/teardown-aws.sh
# =============================================================================
set -euo pipefail

REGION="${AWS_REGION:-us-east-1}"
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

DATA_BUCKET="trend-intelligence-data-${ACCOUNT_ID}"
VECTOR_BUCKET="trend-intelligence-vectors-${ACCOUNT_ID}"

echo "============================================"
echo " Trend Intelligence — AWS Resource Teardown"
echo " Region:  $REGION"
echo " Account: $ACCOUNT_ID"
echo "============================================"
echo ""
read -p "This will DELETE all resources. Continue? (y/N) " confirm
if [[ "$confirm" != "y" && "$confirm" != "Y" ]]; then
  echo "Aborted."
  exit 0
fi

echo ""
echo "[1/6] Deleting DynamoDB table: TrendSources..."
aws dynamodb delete-table --table-name TrendSources --region "$REGION" 2>/dev/null \
  && echo "  -> Deleted." || echo "  -> Not found (skipped)."

echo "[2/7] Deleting DynamoDB table: TrendTopics..."
aws dynamodb delete-table --table-name TrendTopics --region "$REGION" 2>/dev/null \
  && echo "  -> Deleted." || echo "  -> Not found (skipped)."

echo "[3/7] Deleting DynamoDB table: CrawlContentDedup..."
aws dynamodb delete-table --table-name CrawlContentDedup --region "$REGION" 2>/dev/null \
  && echo "  -> Deleted." || echo "  -> Not found (skipped)."

echo "[3/6] Emptying and deleting S3 bucket: $DATA_BUCKET..."
aws s3 rb "s3://$DATA_BUCKET" --force --region "$REGION" 2>/dev/null \
  && echo "  -> Deleted." || echo "  -> Not found (skipped)."

echo "[4/6] Emptying and deleting S3 bucket: $VECTOR_BUCKET..."
aws s3 rb "s3://$VECTOR_BUCKET" --force --region "$REGION" 2>/dev/null \
  && echo "  -> Deleted." || echo "  -> Not found (skipped)."

echo "[5/6] Deleting SQS queue: trend-crawl-jobs..."
QUEUE_URL=$(aws sqs get-queue-url --queue-name trend-crawl-jobs --region "$REGION" \
  --query 'QueueUrl' --output text 2>/dev/null) || true
if [ -n "${QUEUE_URL:-}" ]; then
  aws sqs delete-queue --queue-url "$QUEUE_URL" --region "$REGION"
  echo "  -> Deleted."
else
  echo "  -> Not found (skipped)."
fi

echo "[6/6] Deleting SQS DLQ: trend-crawl-jobs-dlq..."
DLQ_URL=$(aws sqs get-queue-url --queue-name trend-crawl-jobs-dlq --region "$REGION" \
  --query 'QueueUrl' --output text 2>/dev/null) || true
if [ -n "${DLQ_URL:-}" ]; then
  aws sqs delete-queue --queue-url "$DLQ_URL" --region "$REGION"
  echo "  -> Deleted."
else
  echo "  -> Not found (skipped)."
fi

echo ""
echo "Teardown complete."

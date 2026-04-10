#!/usr/bin/env bash
# =============================================================================
# seed-sources.sh — Populate TrendSources DDB table with marketing URLs
#
# Usage:
#   chmod +x scripts/seed-sources.sh
#   ./scripts/seed-sources.sh
# =============================================================================
set -euo pipefail

REGION="${AWS_REGION:-us-east-1}"
TABLE="TrendSources"
NOW=$(date -u +"%Y-%m-%dT%H:%M:%SZ")

echo "============================================"
echo " Seeding $TABLE with marketing sources"
echo "============================================"

put_source() {
  local endpoint="$1"
  local name="$2"
  local category="$3"
  local freq="$4"

  aws dynamodb put-item \
    --table-name "$TABLE" \
    --region "$REGION" \
    --item "{
      \"endpoint\":   {\"S\": \"$endpoint\"},
      \"name\":       {\"S\": \"$name\"},
      \"category\":   {\"S\": \"$category\"},
      \"crawlFrequencyMinutes\": {\"N\": \"$freq\"},
      \"enabled\":    {\"BOOL\": true},
      \"createdAt\":  {\"S\": \"$NOW\"},
      \"updatedAt\":  {\"S\": \"$NOW\"}
    }"

  echo "  + $name ($endpoint)"
}

put_source \
  "https://blog.hubspot.com/marketing" \
  "HubSpot Marketing Blog" \
  "blog" \
  "60"

put_source \
  "https://contentmarketinginstitute.com" \
  "Content Marketing Institute" \
  "blog" \
  "120"

put_source \
  "https://neilpatel.com/blog" \
  "Neil Patel Blog" \
  "blog" \
  "120"

put_source \
  "https://www.socialmediaexaminer.com" \
  "Social Media Examiner" \
  "social" \
  "60"

put_source \
  "https://moz.com/blog" \
  "Moz SEO Blog" \
  "blog" \
  "180"

put_source \
  "https://www.reddit.com/r/marketing" \
  "Reddit r/marketing" \
  "forum" \
  "30"

echo ""
echo "Seeded 6 sources. Verify:"
echo "  aws dynamodb scan --table-name $TABLE --region $REGION --select COUNT"
echo ""
echo "Next step: mvn clean package -DskipTests"

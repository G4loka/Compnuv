#!/usr/bin/env bash
set -euo pipefail
ENDPOINT="${AWS_ENDPOINT_URL:-http://localhost:4566}"
for q in pedidos-novos pedidos-aprovados pedidos-novos-dlq pedidos-aprovados-dlq; do
  url=$(aws --endpoint-url "$ENDPOINT" --no-cli-auto-prompt sqs get-queue-url --queue-name "$q" --query QueueUrl --output text 2>/dev/null) || continue
  attrs=$(aws --endpoint-url "$ENDPOINT" --no-cli-auto-prompt sqs get-queue-attributes --queue-url "$url" \
    --attribute-names ApproximateNumberOfMessages ApproximateNumberOfMessagesNotVisible \
    --query 'Attributes.[ApproximateNumberOfMessages,ApproximateNumberOfMessagesNotVisible]' --output text)
  printf "%-24s visiveis/em-processamento: %s\n" "$q" "$attrs"
done

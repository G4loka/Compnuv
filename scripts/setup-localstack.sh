#!/usr/bin/env bash
set -euo pipefail

ENDPOINT="${AWS_ENDPOINT_URL:-http://localhost:4566}"

if ! curl -s "$ENDPOINT/_localstack/health" >/dev/null 2>&1; then
  echo ">> Subindo LocalStack (docker)..."
  docker run -d --rm --name localstack -p 4566:4566 -e SERVICES=sqs \
    -e LOCALSTACK_AUTH_TOKEN="${LOCALSTACK_AUTH_TOKEN:-}" localstack/localstack >/dev/null
  echo -n ">> Aguardando LocalStack"
  for _ in $(seq 1 90); do
    curl -s "$ENDPOINT/_localstack/health" | grep -q '"sqs": "\(available\|running\)"' && break
    if ! docker ps -q -f name=^localstack$ | grep -q .; then
      echo; echo "!! O container do LocalStack encerrou. Verifique LOCALSTACK_AUTH_TOKEN." >&2; exit 1
    fi
    echo -n "."; sleep 1
  done
  echo
fi

if ! curl -s "$ENDPOINT/_localstack/health" | grep -q '"sqs": "\(available\|running\)"'; then
  echo "!! O SQS nao esta habilitado no LocalStack em $ENDPOINT (confira a variavel SERVICES)." >&2
  exit 1
fi

aws_() { aws --endpoint-url "$ENDPOINT" --no-cli-auto-prompt "$@"; }

criar_fila() {
  local nome="$1"
  local dlq="${nome}-dlq"

  aws_ sqs create-queue --queue-name "$dlq" >/dev/null
  local dlq_url dlq_arn
  dlq_url=$(aws_ sqs get-queue-url --queue-name "$dlq" --query QueueUrl --output text)
  dlq_arn=$(aws_ sqs get-queue-attributes --queue-url "$dlq_url" --attribute-names QueueArn \
            --query Attributes.QueueArn --output text)

  aws_ sqs create-queue --queue-name "$nome" --attributes "{
    \"ReceiveMessageWaitTimeSeconds\": \"20\",
    \"VisibilityTimeout\": \"30\",
    \"RedrivePolicy\": \"{\\\"deadLetterTargetArn\\\":\\\"$dlq_arn\\\",\\\"maxReceiveCount\\\":\\\"3\\\"}\"
  }" >/dev/null
  echo ">> Fila '$nome' pronta (DLQ: $dlq)"
}

criar_fila pedidos-novos
criar_fila pedidos-aprovados

aws_ sqs list-queues

#!/bin/bash
set -e

PROFILE="${1:-local}"

echo "==> Starting with profile: $PROFILE"

if [ "$PROFILE" = "local" ]; then
  echo "==> Starting infra (PostgreSQL + Redis)..."
  docker compose -f docker-compose.dev.yml up -d

  echo "==> Waiting for PostgreSQL..."
  until docker exec banking-postgres pg_isready -U postgres > /dev/null 2>&1; do
    sleep 1
  done
  echo "    PostgreSQL is ready."

  echo "==> Waiting for Redis..."
  until docker exec banking-redis redis-cli ping > /dev/null 2>&1; do
    sleep 1
  done
  echo "    Redis is ready."

elif [ "$PROFILE" = "full" ]; then
  echo "==> Starting all infra (PostgreSQL, Redis, Kafka)..."
  docker compose up -d postgres redis zookeeper kafka kafka-ui

  echo "==> Waiting for PostgreSQL..."
  until docker exec banking-postgres pg_isready -U postgres > /dev/null 2>&1; do
    sleep 1
  done
  echo "    PostgreSQL is ready."

  echo "==> Waiting for Redis..."
  until docker exec banking-redis redis-cli ping > /dev/null 2>&1; do
    sleep 1
  done
  echo "    Redis is ready."

  echo "==> Waiting for Kafka..."
  sleep 5
  echo "    Kafka should be ready."
  PROFILE="default"
fi

echo "==> Starting Banking Backend (spring profile: $PROFILE)..."
./mvnw spring-boot:run -Dspring-boot.run.profiles="$PROFILE"

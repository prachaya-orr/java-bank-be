.PHONY: dev full stop clean test build

# Start local dev (Postgres + Redis only, no Kafka)
dev:
	./run.sh local

# Start with all services including Kafka
full:
	./run.sh full

# Stop all containers
stop:
	docker compose -f docker-compose.dev.yml down
	docker compose down

# Stop and remove volumes
clean:
	docker compose -f docker-compose.dev.yml down -v
	docker compose down -v

# Run tests (no Docker needed)
test:
	./mvnw test

# Build JAR without tests
build:
	./mvnw clean package -DskipTests

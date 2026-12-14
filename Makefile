# Common developer tasks. Run `make help` for the list.
.DEFAULT_GOAL := help
.PHONY: help env up down logs test test-backend test-frontend build smoke clean

help: ## Show available targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-15s %s\n", $$1, $$2}'

env: ## Create .env from .env.example with generated secrets (skips if .env exists)
	@if [ -f .env ]; then echo ".env already exists"; else \
	  cp .env.example .env && chmod 600 .env && \
	  for key in DB_PASSWORD REDIS_PASSWORD JWT_SECRET; do \
	    sed -i "s/^$$key=$$/$$key=$$(openssl rand -hex 32)/" .env; \
	  done && echo "Created .env"; fi

up: ## Build and start the full stack
	docker compose up -d --build --wait

down: ## Stop the stack and keep data volumes
	docker compose down

logs: ## Follow service logs
	docker compose logs -f

test: test-backend test-frontend ## Run all unit and integration tests

test-backend: ## Backend tests (integration tests use Testcontainers when Docker is available)
	mvn -B -ntp -f backend/pom.xml verify

test-frontend: ## Frontend tests
	cd frontend && npm ci --no-audit --no-fund && npm test

build: ## Build the backend runtime and the frontend bundle
	backend/build-runtime.sh -DskipTests
	cd frontend && npm ci --no-audit --no-fund && npm run build

smoke: ## HTTP checkout smoke test against a running, disposable, seeded stack
	python3 deploy/smoke.py

clean: ## Remove build output
	rm -rf backend/target frontend/dist artifacts

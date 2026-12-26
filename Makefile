# Testcontainers needs these two variables when Docker runs in Colima.
COLIMA_SOCK := $(HOME)/.colima/default/docker.sock
ifneq ($(wildcard $(COLIMA_SOCK)),)
export DOCKER_HOST := unix://$(COLIMA_SOCK)
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE := /var/run/docker.sock
endif

test:
	./mvnw -B verify

infra:
	docker compose up -d --wait

up:
	docker compose --profile app --profile observe up -d --build --wait

down:
	docker compose --profile app --profile observe down

.PHONY: test infra up down

e2e:
	./scripts/e2e.py

replay:
	set -a && . ./.env && ./scripts/replay-catalog.py

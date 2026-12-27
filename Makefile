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

chaos:
	./scripts/chaos.py

# make dlq T=ORDER_EVENTS, then make dlq-replay T=ORDER_EVENTS
dlq:
	@set -a && . ./.env && ./scripts/dead-letters.py list $(T)

dlq-replay:
	@set -a && . ./.env && ./scripts/dead-letters.py replay $(T)

replay:
	set -a && . ./.env && ./scripts/replay-catalog.py

# make ask Q="why did checkout errors spike?" AT=2026-01-31T20:03:00+05:30
ask:
	@set -a && . ./.env && ./scripts/ask.py "$(Q)" $(AT)

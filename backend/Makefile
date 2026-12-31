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

# On a public server: the same stack behind HTTPS (docs/DEPLOY.md).
SERVER := docker compose -f compose.yaml -f deploy/server/compose.server.yaml --profile app --profile observe

server-up:
	$(SERVER) up -d --build --wait

server-down:
	$(SERVER) down

# make load URL=https://your.domain RATE=500
load:
	k6 run -e BASE_URL=$(or $(URL),http://localhost:8080) $(if $(RATE),-e RATE=$(RATE)) \
		$(if $(STOCK),-e STOCK=$(STOCK)) $(if $(USERS),-e USERS=$(USERS)) $(if $(PEAK),-e PEAK=$(PEAK)) \
		load/flash-sale.js

.PHONY: server-up server-down load

# The developer and operator tools (the tools module).
TOOLS := java -jar tools/target/tools.jar

tools-jar:
	@./mvnw -q -B -pl tools -am package -DskipTests

e2e: tools-jar
	$(TOOLS) e2e

chaos: tools-jar
	$(TOOLS) chaos

# make dlq T=ORDER_EVENTS, then make dlq-replay T=ORDER_EVENTS
dlq: tools-jar
	@$(TOOLS) dead-letters list $(T)

dlq-replay: tools-jar
	@$(TOOLS) dead-letters replay $(T)

replay: tools-jar
	$(TOOLS) replay

# make ask Q="why did checkout errors spike?" AT=2026-01-31T20:03:00+05:30
ask: tools-jar
	@$(TOOLS) ask "$(Q)" $(AT)

# Puts stock behind the website's products (needs eval mode): make shop-stock [UNITS=100]
shop-stock: tools-jar
	$(TOOLS) shop-stock $(UNITS)

.PHONY: tools-jar e2e chaos dlq dlq-replay replay ask shop-stock

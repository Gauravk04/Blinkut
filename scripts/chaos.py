#!/usr/bin/env python3
"""Kill the consumers in the middle of a sale and show that nothing is lost or applied twice.

Runs against the local Compose stack only.
"""
import json
import subprocess
import time
import uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

from shop import Status, await_catalog, buy, seed

STORE = "chaos"
STOCK = USERS = 40
CONSUMERS = ["notification-worker", "catalog-service"]
GROUP, TOPIC = "notification-worker", "order.events"
# The broker keeps a killed consumer in its group until the session times out.
GROUP_LIMIT_SECONDS = 90
RECOVERY_LIMIT_SECONDS = 90


def compose(*args, check=True):
    return subprocess.run(["docker", "compose", "--profile", "app", *args], capture_output=True, text=True,
                          check=check)


def notifications(order_ids):
    """Notification count per order, read straight from the database."""
    listed = ",".join(f"'{uuid.UUID(order_id)}'" for order_id in order_ids)
    query = ("SELECT order_id, count(*) FROM notification.notification "
             f"WHERE order_id IN ({listed}) GROUP BY order_id")
    result = compose("exec", "-T", "postgres", "psql", "-U", "blinkut", "-d", "blinkut", "-At", "-F", " ", "-c", query)
    return {order_id: int(count) for order_id, count in (line.split() for line in result.stdout.splitlines())}


def wait_for(limit, condition, failure):
    deadline = time.time() + limit
    while time.time() < deadline:
        value = condition()
        if value:
            return value
        time.sleep(1)
    raise AssertionError(failure)


def rpk_group(*args):
    return json.loads(compose("exec", "-T", "redpanda", "rpk", "group", *args, "--format", "json").stdout)


def lag():
    """Events the group has yet to handle."""
    return rpk_group("describe", GROUP)[0]["total_lag"]


def rewind_group():
    """Moves the group back to the first event, which the broker allows only once the group is empty."""
    # rpk exits with 0 even when the broker refuses, so look at each partition's result.
    return not any(partition.get("error") for partition in rpk_group("seek", GROUP, "--to", "start",
                                                                     "--topics", TOPIC))


product = "p-" + uuid.uuid4().hex[:8]
users = seed(STORE, product, STOCK, USERS)
half = USERS // 2
try:
    with ThreadPoolExecutor(max_workers=USERS) as pool:
        first = list(pool.map(lambda user: buy(user, STORE, product), users[:half]))
        first_ids = [order["id"] for order in first if order]
        wait_for(RECOVERY_LIMIT_SECONDS, lambda: len(notifications(first_ids)) == len(first_ids),
                 "the first orders were never notified")
        print(f"first {len(first_ids)} orders notified")
        second = [pool.submit(buy, user, STORE, product) for user in users[half:]]
        time.sleep(1)
        compose("kill", *CONSUMERS)
        print("killed", " and ".join(CONSUMERS), "with orders in flight")
        orders = first + [future.result() for future in second]

    outcomes = Counter(order["status"].value for order in orders if order)
    order_ids = [order["id"] for order in orders if order]
    missed = len(order_ids) - len(notifications(order_ids))
    print(f"sale finished with them down: {dict(outcomes)}; {missed} of {len(order_ids)} orders not notified")
    assert missed, "the consumers missed nothing, so this run proves nothing"

    wait_for(GROUP_LIMIT_SECONDS, rewind_group, "could not rewind the consumer group")
    queued = lag()
    assert queued > len(order_ids), f"only {queued} events queued, so the rewind did not take effect"
    print(f"rewound {GROUP} to the start of {TOPIC}: {queued} events to be delivered again")
finally:
    compose("up", "-d", "--wait", "--no-deps", "--no-recreate", *CONSUMERS)

started = time.time()
wait_for(RECOVERY_LIMIT_SECONDS, lambda: lag() == 0, "the consumer never caught up")
print(f"backlog cleared {time.time() - started:.1f}s after the services were healthy again")
assert len(notifications(order_ids)) == len(order_ids), "some orders were never notified"
repeated = {order_id: count for order_id, count in notifications(order_ids).items() if count != 1}
assert not repeated, f"notified more than once: {repeated}"
left = STOCK - outcomes[Status.CONFIRMED.value]
print(f"catalog showed {left} left after {await_catalog(users[0], STORE, product, left):.1f}s")
print("PASS: nothing lost, nothing applied twice")

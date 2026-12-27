#!/usr/bin/env python3
"""End-to-end check of reserve, checkout and payment against a running stack."""
import json
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from enum import Enum

GATEWAY = "http://localhost:8080"
STOCK, USERS = 20, 60
CATALOG_LIMIT_SECONDS = 10
CATALOG_POLL_SECONDS = 0.2  # stays under the per-user rate limit


class Status(str, Enum):
    PENDING_PAYMENT = "PENDING_PAYMENT"
    CONFIRMING = "CONFIRMING"
    CONFIRMED = "CONFIRMED"
    CANCELLING = "CANCELLING"
    CANCELLED = "CANCELLED"
    REFUNDING = "REFUNDING"
    REFUNDED = "REFUNDED"


FINISHED = {Status.CONFIRMED, Status.CANCELLED, Status.REFUNDED}


def call(method, url, body=None, headers=None):
    request = urllib.request.Request(url, method=method, headers={"Content-Type": "application/json", **(headers or {})},
                                     data=None if body is None else json.dumps(body).encode())
    while True:
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            if error.code != 429:
                return error.code, json.load(error)
            time.sleep(int(error.headers["Retry-After"]))


def buy(user):
    auth = {"Authorization": "Bearer " + user["token"]}
    status, reservation = call("POST", GATEWAY + "/api/cart/reserve",
                               {"store_id": "e2e", "product_id": product, "qty": 1}, auth)
    if status == 409:
        return None
    assert status == 200, (status, reservation)
    headers = {**auth, "Idempotency-Key": str(uuid.uuid4())}
    body = {"reservation_id": reservation["reservation_id"]}
    status, order = call("POST", GATEWAY + "/api/checkout", body, headers)
    assert status == 200, (status, order)
    status, again = call("POST", GATEWAY + "/api/checkout", body, headers)
    assert status == 200 and again["id"] == order["id"], ("repeat created another order", again)
    deadline = time.time() + 120
    while time.time() < deadline:
        state = Status(call("GET", GATEWAY + "/api/orders/"+ order["id"], headers=auth)[1]["status"])
        if state in FINISHED:
            return state
        time.sleep(0.5)
    raise AssertionError("order " + order["id"] + " never finished")


def await_catalog(user, expected):
    """Waits until the catalog shows the expected stock; returns how long that took."""
    auth = {"Authorization": "Bearer " + user["token"]}
    started = time.time()
    while time.time() - started < CATALOG_LIMIT_SECONDS:
        status, body = call("GET", GATEWAY + "/api/stores/e2e/products", headers=auth)
        assert status == 200, (status, body)
        if {p["product_id"]: p["available"] for p in body["products"]}.get(product) == expected:
            return time.time() - started
        time.sleep(CATALOG_POLL_SECONDS)
    raise AssertionError(f"catalog never showed {expected}: {body}")


product = "p-" + uuid.uuid4().hex[:8]
status, setup = call("POST", GATEWAY + "/api/eval/setup",
                     {"store_id": "e2e", "product_id": product, "stock": STOCK, "users": USERS})
assert status == 200, (status, setup)
print(f"catalog showed the seeded stock after {await_catalog(setup['users'][0], STOCK):.1f}s")
started = time.time()
with ThreadPoolExecutor(max_workers=USERS) as pool:
    results = list(pool.map(buy, setup["users"]))
outcomes = Counter(r.value if r else "SOLD_OUT" for r in results)
print(f"{dict(outcomes)} in {time.time() - started:.1f}s")
assert sum(r is not None for r in results) == STOCK, "reservations differ from stock"
assert outcomes[Status.REFUNDED.value] == 0, "unexpected refunds"
left = STOCK - outcomes[Status.CONFIRMED.value]
print(f"catalog showed {left} left after {await_catalog(setup['users'][0], left):.1f}s")
print("PASS")

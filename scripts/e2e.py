#!/usr/bin/env python3
"""End-to-end check of reserve, checkout and payment against a running stack."""
import time
import uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

from shop import Status, await_catalog, buy, seed

STORE = "e2e"
STOCK, USERS = 20, 60

product = "p-" + uuid.uuid4().hex[:8]
users = seed(STORE, product, STOCK, USERS)
print(f"catalog showed the seeded stock after {await_catalog(users[0], STORE, product, STOCK):.1f}s")
started = time.time()
with ThreadPoolExecutor(max_workers=USERS) as pool:
    orders = list(pool.map(lambda user: buy(user, STORE, product), users))
outcomes = Counter(order["status"].value if order else "SOLD_OUT" for order in orders)
print(f"{dict(outcomes)} in {time.time() - started:.1f}s")
assert sum(order is not None for order in orders) == STOCK, "reservations differ from stock"
assert outcomes[Status.REFUNDED.value] == 0, "unexpected refunds"
left = STOCK - outcomes[Status.CONFIRMED.value]
print(f"catalog showed {left} left after {await_catalog(users[0], STORE, product, left):.1f}s")
print("PASS")

"""A shopper talking to the gateway, shared by the end-to-end and chaos checks."""
import json
import time
import urllib.error
import urllib.request
import uuid
from enum import Enum

GATEWAY = "http://localhost:8080"
CATALOG_LIMIT_SECONDS = 10
CATALOG_POLL_SECONDS = 0.2  # stays under the per-user rate limit
ORDER_LIMIT_SECONDS = 120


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


def _auth(user):
    return {"Authorization": "Bearer " + user["token"]}


def seed(store, product, stock, users):
    status, setup = call("POST", GATEWAY + "/api/eval/setup",
                         {"store_id": store, "product_id": product, "stock": stock, "users": users})
    assert status == 200, (status, setup)
    return setup["users"]


def buy(user, store, product):
    """Reserves and checks out one unit; returns the finished order, or None when sold out."""
    auth = _auth(user)
    status, reservation = call("POST", GATEWAY + "/api/cart/reserve",
                               {"store_id": store, "product_id": product, "qty": 1}, auth)
    if status == 409:
        return None
    assert status == 200, (status, reservation)
    headers = {**auth, "Idempotency-Key": str(uuid.uuid4())}
    body = {"reservation_id": reservation["reservation_id"]}
    status, order = call("POST", GATEWAY + "/api/checkout", body, headers)
    assert status == 200, (status, order)
    status, again = call("POST", GATEWAY + "/api/checkout", body, headers)
    assert status == 200 and again["id"] == order["id"], ("repeat created another order", again)
    deadline = time.time() + ORDER_LIMIT_SECONDS
    while time.time() < deadline:
        state = Status(call("GET", GATEWAY + "/api/orders/" + order["id"], headers=auth)[1]["status"])
        if state in FINISHED:
            return {"id": order["id"], "status": state}
        time.sleep(0.5)
    raise AssertionError("order " + order["id"] + " never finished")


def await_catalog(user, store, product, expected):
    """Waits until the catalog shows the expected stock; returns how long that took."""
    started = time.time()
    while time.time() - started < CATALOG_LIMIT_SECONDS:
        status, body = call("GET", f"{GATEWAY}/api/stores/{store}/products", headers=_auth(user))
        assert status == 200, (status, body)
        if {p["product_id"]: p["available"] for p in body["products"]}.get(product) == expected:
            return time.time() - started
        time.sleep(CATALOG_POLL_SECONDS)
    raise AssertionError(f"catalog never showed {expected}: {body}")

#!/usr/bin/env python3
"""List or replay dead-lettered events. Needs JWT_SECRET in the environment."""
import argparse
import json
import os
import urllib.parse
import urllib.request
from enum import Enum

from service_token import service_token


class Topic(Enum):
    """Each topic with the service that consumes it."""

    INVENTORY_EVENTS = os.environ.get("CATALOG_URL", "http://localhost:8084")
    ORDER_EVENTS = os.environ.get("NOTIFICATION_URL", "http://localhost:8085")


class Action(Enum):
    LIST = "list"
    REPLAY = "replay"


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("action", choices=[action.value for action in Action])
parser.add_argument("topic", choices=[topic.name for topic in Topic])
parser.add_argument("--limit", type=int, default=100)
args = parser.parse_args()

action = Action(args.action)
path = "/internal/dead-letters" + ("/replay" if action is Action.REPLAY else "")
query = urllib.parse.urlencode({"topic": args.topic, "limit": args.limit})
request = urllib.request.Request(f"{Topic[args.topic].value}{path}?{query}",
                                 method="POST" if action is Action.REPLAY else "GET",
                                 headers={"Authorization": "Bearer " + service_token("dead-letter-tool")})
with urllib.request.urlopen(request, timeout=30) as response:
    print(json.dumps(json.load(response), indent=2))

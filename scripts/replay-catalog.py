#!/usr/bin/env python3
"""Rebuild the catalog read model from the event log. Needs JWT_SECRET in the environment."""
import json
import os
import urllib.request

from service_token import service_token

CATALOG = os.environ.get("CATALOG_URL", "http://localhost:8084")

request = urllib.request.Request(CATALOG + "/internal/catalog/replay", method="POST",
                                 headers={"Authorization": "Bearer " + service_token("replay-tool")})
with urllib.request.urlopen(request, timeout=10) as response:
    print("replaying", json.load(response)["partitions"], "partitions")

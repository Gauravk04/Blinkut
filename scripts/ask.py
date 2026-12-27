#!/usr/bin/env python3
"""Ask the ops copilot a question. Needs JWT_SECRET in the environment.

    ask.py "why did checkout errors spike at 20:03?" [2026-01-31T20:03:00+05:30]
"""
import json
import os
import sys
import urllib.request

from service_token import service_token

OPS = os.environ.get("OPS_URL", "http://localhost:8086")
TIMEOUT_SECONDS = 180  # the model may take several tool calls

if len(sys.argv) < 2:
    sys.exit(__doc__)
body = {"question": sys.argv[1]}
if len(sys.argv) > 2:
    body["at"] = sys.argv[2]
request = urllib.request.Request(OPS + "/api/ops/ask", data=json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json",
                                          "Authorization": "Bearer " + service_token("ask-tool")})
with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
    print(json.dumps(json.load(response), indent=2))

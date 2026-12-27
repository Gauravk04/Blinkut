"""A short-lived service token for operator scripts. Needs JWT_SECRET in the environment."""
import base64
import hashlib
import hmac
import json
import os
import time


def _encode(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=")


def service_token(subject):
    now = int(time.time())
    header = {"alg": "HS256", "typ": "JWT"}
    claims = {"sub": subject, "roles": ["SERVICE"], "iat": now, "exp": now + 60}
    unsigned = _encode(json.dumps(header).encode()) + b"." + _encode(json.dumps(claims).encode())
    signature = _encode(hmac.new(os.environ["JWT_SECRET"].encode(), unsigned, hashlib.sha256).digest())
    return (unsigned + b"." + signature).decode()

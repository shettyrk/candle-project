"""Smoke test a freshly seeded, disposable local Compose store."""
import json
import os
from urllib.request import Request, urlopen
from uuid import uuid4

base = os.environ.get("SMOKE_URL", "http://localhost:8080")
headers = {"X-Guest-Token": str(uuid4()), "Content-Type": "application/json"}

def call(path, body=None, extra=None):
    request = Request(base + "/api/v1" + path,
                      headers={**headers, **(extra or {})},
                      data=None if body is None else json.dumps(body).encode())
    with urlopen(request, timeout=15) as response:
        payload = response.read()
        return json.loads(payload) if payload else None

assert b"Glow &amp; Wick" in urlopen(base).read()
product = call("/products?q=Amber%20Afterglow")["items"][0]
variant = product["variants"][0]
call("/cart/items", {"variantId": variant["id"], "quantity": 1})
assert call("/cart")["subtotal"] == variant["price"]
quote = call("/checkout/quote", {"couponCode": "GLOW10", "deliveryMethod": "STANDARD"})
address = dict(name="Smoke buyer", phone="9999999999", line1="1 Test Road",
               city="Pune", state="Maharashtra", pin="411001")
body = dict(email="smoke@example.test", shippingAddress=address, paymentMethod="COD",
            deliveryMethod="STANDARD", couponCode="GLOW10")
key = {"Idempotency-Key": str(uuid4())}
order = call("/checkout", body, key)
assert order["status"] == "CONFIRMED" and order["total"] == quote["total"]
assert call("/checkout", body, key)["id"] == order["id"]
assert call("/orders/" + order["id"])["items"][0]["quantity"] == 1
assert call("/cart")["items"] == []
print("Seeded catalog, guest bag, coupon quote, COD checkout, retry and order history passed.")

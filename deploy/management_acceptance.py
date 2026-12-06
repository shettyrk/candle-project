"""Exercise catalog publication and fulfillment against a disposable Compose store."""
import json
import os
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from uuid import uuid4

BASE = os.environ.get("SMOKE_URL", "http://localhost:8080") + "/api/v1"


def call(method, path, data=None, headers=None):
    req = Request(BASE + path, method=method, headers={"Content-Type": "application/json", **(headers or {})},
                  data=None if data is None else json.dumps(data).encode())
    with urlopen(req, timeout=30) as response:
        content = response.read()
        if content:
            return json.loads(content) if "json" in response.headers.get("Content-Type", "") else content.decode()


def run():
    marker = uuid4().hex[:12]
    auth = call("POST", "/auth/login", {"email": os.environ["ADMIN_EMAIL"], "password": os.environ["ADMIN_PASSWORD"]})
    admin = {"Authorization": "Bearer " + auth["accessToken"]}
    studio=call("GET","/admin/studio",headers=admin)
    try:
        call("PUT","/admin/studio",{**studio,"announcement":marker,"contactEmail":"care@example.test"},admin)
        display=call("GET","/studio")
        assert display["announcement"]==marker and display["contactEmail"]=="care@example.test"
        assert "emailBody" not in display
    finally:
        call("PUT","/admin/studio",studio,admin)
    username = f"buyer-{marker}@example.test"
    customer = call("POST", "/auth/register", {"name": "Acceptance buyer", "email": username, "password": uuid4().hex})
    buyer = {"Authorization": "Bearer " + customer["accessToken"], "X-Guest-Token": str(uuid4())}
    call("POST", "/admin/categories", {"name": marker, "slug": marker}, admin)
    cat = next(c for c in call("GET", "/categories") if c["slug"] == marker)
    product = dict(slug=marker, name="Acceptance " + marker, description="Handmade soy candle",
                   categoryId=cat["id"], fragrance="Cedar", waxType="Soy", status="DRAFT",
                   images=["/images/amber.webp", "/images/amber-detail.webp"],
                   variants=[dict(name="Classic", price=1000, stock=5, sku="SKU-"+marker, size="Medium", originalPrice=1200, costPrice=350, lowStockThreshold=3, image="/images/amber-detail.webp"), dict(name="Large", price=1300, stock=1)])
    pid = call("POST", "/admin/products", product, admin)["id"]
    assert call("GET", "/products?q=" + marker)["total"] == 0
    assert call("GET", f"/admin/products/{pid}", headers=admin)["status"] == "DRAFT"
    call("POST", "/admin/products/publication", {"ids": [pid], "status": "ACTIVE"}, admin)
    public = call("GET", "/products/" + marker)
    assert len(public["images"]) == len(public["variants"]) == 2
    term = call("POST", "/admin/terms", dict(kind="FAMILY",name=marker,products=[pid]), admin)
    assert call("GET", "/products/"+marker)["specifications"]["Fragrance family"] == marker
    call("PUT", "/admin/terms/"+str(term["id"]), dict(kind="FAMILY",name="Cedar "+marker,products=[pid]), admin)
    assert call("GET", "/products/"+marker)["specifications"]["Fragrance family"] == "Cedar "+marker
    call("DELETE", "/admin/terms/"+str(term["id"]), headers=admin)
    collection = dict(name=marker, slug=marker, active=True, products=[pid], startsOn="2099-01-01",featured=True)
    cid = call("POST","/admin/collections",collection,admin)["id"]
    assert all(c["slug"] != marker for c in call("GET","/collections"))
    call("PUT","/admin/collections/"+str(cid),{**collection,"startsOn":None},admin)
    assert any(c["slug"] == marker and c["featured"] for c in call("GET","/collections"))
    assert call("GET","/admin/products?"+urlencode(dict(collection=marker,category=marker,stock="AVAILABLE",q=marker,sort="price-asc")),headers=admin)["total"]==1
    variant, last = public["variants"]
    assert variant["sku"]=="SKU-"+marker and variant["originalPrice"]==1200 and variant["image"]=="/images/amber-detail.webp"
    assert "costPrice" not in variant
    private=call("GET",f"/admin/products/{pid}",headers=admin)["variants"][0]
    assert private["costPrice"]==350 and private["lowStockThreshold"]==3
    call("POST", "/cart/items", {"variantId": variant["id"], "quantity": 1}, buyer)
    call("PUT", "/cart/items/" + str(variant["id"]), {"quantity": 2}, buyer)
    addr = dict(name="Acceptance buyer", phone="9999999999", line1="1 Studio Road", city="Pune", state="Maharashtra", pin="411001")
    fee = call("GET","/checkout/options")["giftWrapFee"]
    body = dict(giftWrap=True,giftMessage="For the celebration",email=username, shippingAddress=addr, paymentMethod="COD", deliveryMethod="STANDARD", couponCode="GLOW10")
    headers = {**buyer, "Idempotency-Key": str(uuid4())}
    order = call("POST", "/checkout", body, headers)
    oid = order["id"]
    assert order["discount"] == 200 and call("POST", "/checkout", body, headers)["id"] == oid
    assert any(o["id"] == oid for o in call("GET", "/orders", headers=buyer)["items"])
    assert call("GET", "/admin/orders?" + urlencode({"q": oid}), headers=admin)["total"] == 1
    call("POST",f"/admin/orders/{oid}/notes",{"body":"Pack separately"},admin)
    management=call("GET",f"/admin/orders/{oid}",headers=admin)
    assert management["supportNotes"][0]["body"]=="Pack separately" and "PROCESSING" in management["allowedTransitions"]
    assert "supportNotes" not in call("GET",f"/orders/{oid}",headers=buyer)
    for status in ("PROCESSING", "SHIPPED", "OUT_FOR_DELIVERY", "DELIVERED"):
        call("PUT", f"/admin/orders/{oid}/status", dict(status=status, carrier="Manual carrier", trackingNumber=marker), admin)
    criteria = dict(q=oid,orderStatus="COMPLETED",paymentStatus="PAID",fulfillmentStatus="DELIVERED",sort="total-desc")
    assert call("GET","/admin/orders?"+urlencode(criteria),headers=admin)["total"]==1
    assert call("GET","/admin/orders?"+urlencode({**criteria,"paymentStatus":"PENDING"}),headers=admin)["total"]==0
    assert call("GET","/admin/orders?"+urlencode({**criteria,"to":"2001-01-01"}),headers=admin)["total"]==0
    delivered = call("GET", "/orders/" + oid, headers=buyer)
    assert delivered["status"] == "DELIVERED" and delivered["trackingNumber"] == marker
    assert delivered["giftWrap"] and delivered["giftWrapFee"] == fee and delivered["giftMessage"] == body["giftMessage"]
    assert delivered["financialStatus"] == "PAID" and delivered["fulfillmentStatus"] == "DELIVERED"
    assert delivered["timeline"][-1]["status"] == "DELIVERED"
    assert marker in call("GET", f"/orders/{oid}/invoice", headers=buyer)
    assert call("GET", "/products/" + marker)["variants"][0]["stock"] == 3
    call("POST", f"/products/{pid}/reviews",dict(title="Cedar gift",rating=5,comment="Burned evenly"),buyer)
    assert not call("GET",f"/products/{pid}/reviews")["items"]
    rid=call("GET","/account/reviews",headers=buyer)[0]["id"]
    call("PUT",f"/admin/reviews/{rid}",dict(status="PUBLISHED"),admin)
    published=call("GET",f"/products/{pid}/reviews",headers=buyer)["items"][0]
    assert published["verifiedPurchase"] and published["own"] and published["title"]=="Cedar gift"
    call("POST",f"/reviews/{rid}/reports",dict(reason="Please review wording"),admin)
    reported=next(r for r in call("GET","/admin/reviews",headers=admin) if r["id"]==rid)
    assert reported["reports"]=="Please review wording"
    call("PUT",f"/admin/reviews/{rid}",dict(status="REJECTED",reason="Moderated"),admin)
    assert not call("GET",f"/products/{pid}/reviews")["items"]
    actors = [{"X-Guest-Token": str(uuid4()), "Idempotency-Key": str(uuid4())} for _ in range(2)]
    for actor in actors:
        call("POST", "/cart/items", {"variantId": last["id"], "quantity": 1}, actor)

    def purchase(actor):
        try:
            return call("POST", "/checkout", {**body, "couponCode": None}, actor)["status"]
        except HTTPError as error:
            return error.code

    with ThreadPoolExecutor(max_workers=2) as pool:
        outcomes = list(pool.map(purchase, actors))
    assert outcomes.count("CONFIRMED") == outcomes.count(409) == 1, outcomes
    assert call("GET", "/products/" + marker)["variants"][1]["stock"] == 0
    assert call("GET", "/admin/dashboard", headers=admin)["orders"] >= 2
    for kind in ("products","orders","inventory"):
        report=call("GET", "/admin/exports/"+kind, headers=admin)
        assert len(report.splitlines())>=2 and "," in report.splitlines()[0]
    call("POST","/contact",{"name":marker,"email":username,"topic":"WEDDING","message":"Wedding candle gift boxes"})
    inquiry=next(r for r in call("GET","/admin/messages",headers=admin) if r["name"]==marker)
    call("PUT","/admin/messages/"+str(inquiry["id"]),{"status":"IN_PROGRESS","notes":"Prepare gift estimate"},admin)
    print("Passed gift snapshots, financial and shipping states, CSV exports, and gifting inquiry management.")
    print("Passed draft publication, COD purchase, idempotency, manual fulfillment, invoice, and concurrent stock checks.")


if __name__ == "__main__":
    run()

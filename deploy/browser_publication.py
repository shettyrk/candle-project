"""Publish a product through the management portal with two actual S3-compatible image uploads."""
import os
import struct
import uuid
import zlib
from playwright.sync_api import sync_playwright, expect

base=os.environ.get("SMOKE_URL","http://localhost:8080")
marker="browser-"+uuid.uuid4().hex[:12]


def png(rgb):
    def chunk(kind, data):
        return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data))
    return b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(bytes([0,*rgb])))+chunk(b"IEND",b"")


with sync_playwright() as p, p.chromium.launch() as browser:
    page=browser.new_page()
    page.goto(base+"/admin/login")
    page.get_by_label("Email",exact=True).fill(os.environ["ADMIN_EMAIL"])
    page.get_by_label("Password",exact=True).fill(os.environ["ADMIN_PASSWORD"])
    page.get_by_role("button",name="Sign in",exact=True).click()
    expect(page).to_have_url(base+"/admin/dashboard")
    page.goto(base+"/admin/categories")
    page.get_by_text("Add category",exact=True).click()
    page.get_by_placeholder("Category name").fill(marker)
    page.get_by_placeholder("category-slug").fill(marker)
    page.get_by_role("button",name="Save category",exact=True).click()
    expect(page.get_by_role("status")).to_contain_text("Category saved")
    page.goto(base+"/admin/products/new")
    form=page.locator("form.panel")
    for name,value in {"name":marker,"slug":marker,"description":"Publication workflow candle","fragrance":"Amber","waxType":"Soy"}.items():
        form.locator(f"[name={name}]").fill(value)
    form.locator("select[name=categoryId]").select_option(label=marker)
    for i,color in enumerate([(230,210,190),(100,80,70)]):
        with page.expect_response(lambda r:r.url.endswith("/api/v1/admin/images") and r.request.method=="POST") as upload:
            form.locator("input[type=file]").set_input_files({"name":f"photo-{i}.png","mimeType":"image/png","buffer":png(color)})
        assert upload.value.ok, upload.value.status
        expect(form.get_by_label("Photo description")).to_have_count(i+1)
        form.get_by_label("Photo description").nth(i).fill(f"Product view {i+1}")
    form.get_by_role("button",name="Add variant").click()
    for i,(name,price,stock) in enumerate([("Classic","800","4"),("Tall","1200","6")]):
        form.get_by_label("Variant name",exact=True).nth(i).fill(name)
        form.get_by_label("Price (₹)",exact=True).nth(i).fill(price)
        form.get_by_label("Stock",exact=True).nth(i).fill(stock)
    form.get_by_text("SKU, pricing and inventory details",exact=True).first.click()
    form.get_by_label("Cost price",exact=True).first.fill("240")
    form.get_by_label("SKU",exact=True).first.fill("GW-"+marker)
    form.get_by_label("Original price",exact=True).first.fill("900")
    form.get_by_label("Low-stock threshold").first.fill("2")
    form.get_by_role("button",name="Save product").click()
    expect(page).to_have_url(base+"/admin/products")
    assert page.request.get(base+"/api/v1/products?q="+marker).json()["total"]==0
    page.get_by_label("Search products").fill(marker)
    # The previous rows stay on screen until the search returns.
    rows=page.locator(".admin-row")
    expect(rows).to_have_count(1)
    expect(rows).to_contain_text(marker)
    rows.get_by_role("button",name="Edit",exact=True).click()
    form=page.locator("form.panel")
    form.locator("select[name=status]").select_option("ACTIVE")
    form.get_by_role("button",name="Save product").click()
    expect(page).to_have_url(base+"/admin/products")
    buyer=browser.new_page()
    buyer.goto(base+"/products/"+marker)
    expect(buyer.get_by_role("heading",name=marker,exact=True)).to_be_visible()
    product=buyer.request.get(base+"/api/v1/products/"+marker).json()
    assert [v["price"] for v in product["variants"]]==[800,1200]
    assert [v["stock"] for v in product["variants"]]==[4,6]
    assert product["variants"][0]["sku"]=="GW-"+marker and product["variants"][0]["originalPrice"]==900
    assert "costPrice" not in product["variants"][0]
    buyer.get_by_role("button",name="Enlarge photo of "+marker).click()
    expect(buyer.get_by_role("dialog")).to_be_visible()
    buyer.keyboard.press("Escape")
    expect(buyer.get_by_role("dialog")).to_be_hidden()
    assert len(set(product["images"]))==2
    for image in product["images"]:
        response=buyer.request.get(base+image)
        assert response.ok and response.body().startswith(b"\x89PNG")
    print("Passed category creation, two image uploads, two variants, draft visibility, publication and storefront image retrieval.")

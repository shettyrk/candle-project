"""Audit normal customer and administrator navigation in a disposable store."""
import os
import re
import uuid
from playwright.sync_api import sync_playwright, expect

base = os.environ.get("SMOKE_URL", "http://localhost:8080")


def visit(page, paths):
    failures = []
    errors = []
    def response(res):
        if res.status >= 400:
            failures.append(f"{res.status} {res.url.split('?')[0]}")
    page.on("response", response)
    page.on("pageerror", lambda err: errors.append(str(err)))
    for path in paths:
        page.evaluate("""p=>{history.pushState({},'',p);window.dispatchEvent(new PopStateEvent('popstate'))}""", path)
        page.wait_for_load_state("networkidle")
        expect(page.locator("main").last).to_contain_text(re.compile(r"\S.{3}"))
        assert len(page.locator("main").last.inner_text().strip()) > 3, path
        assert not page.get_by_role("heading", name="Page not found", exact=True).count(), path
        assert not failures and not errors, (path, failures, errors)
    return len(paths)


with sync_playwright() as runner, runner.chromium.launch() as browser:
    admin = browser.new_context()
    page = admin.new_page()
    page.goto(base + "/admin/login")
    page.get_by_label("Email", exact=True).fill(os.environ["ADMIN_EMAIL"])
    page.get_by_label("Password", exact=True).fill(os.environ["ADMIN_PASSWORD"])
    page.get_by_role("button",name="Sign in",exact=True).click()
    expect(page).to_have_url(base + "/admin/dashboard")
    credentials = admin.request.post(base+"/api/v1/auth/login",data={"email":os.environ["ADMIN_EMAIL"],"password":os.environ["ADMIN_PASSWORD"]}).json()
    headers = {"Authorization":"Bearer "+credentials["accessToken"]}
    order = admin.request.get(base+"/api/v1/admin/orders", headers=headers).json()["items"][0]["id"]
    customer = admin.request.get(base+"/api/v1/admin/customers",headers=headers).json()[0]["id"]
    product = admin.request.get(base+"/api/v1/products").json()["items"][0]
    paths = "dashboard products products/new categories collections inventory inventory/adjustments orders payments refunds shipments customers coupons reviews marketing newsletter content media analytics reports notifications audit-logs settings settings/general settings/shipping settings/payments settings/taxes settings/email settings/security profile".split()
    paths.extend([f"products/{product['id']}",f"products/{product['id']}/edit",f"orders/{order}",f"customers/{customer}"])
    admin_count = visit(page,["/admin/"+p for p in paths])
    page.goto(base+"/admin/orders")
    page.get_by_label("Search orders").fill(order)
    page.get_by_label("Sort orders").select_option("total-desc")
    page.get_by_role("button",name=re.compile(re.escape(order))).click()
    note="Packing note "+uuid.uuid4().hex[:10]
    page.get_by_label("New internal note").fill(note)
    page.get_by_role("button",name="Add note",exact=True).click()
    expect(page.get_by_text(note,exact=False).first).to_be_visible()
    page.reload()
    expect(page.get_by_text(note,exact=False).first).to_be_visible()
    expect(page.get_by_role("heading",name="Order timeline")).to_be_visible()
    admin.close()
    buyer=browser.new_context()
    page=buyer.new_page()
    page.goto(base+"/register")
    page.get_by_label("Name",exact=True).fill("Navigation buyer")
    page.get_by_label("Email",exact=True).fill(f"nav-{uuid.uuid4()}@example.test")
    page.get_by_label("Password",exact=True).fill(uuid.uuid4().hex)
    page.get_by_role("button",name="Register",exact=True).click()
    expect(page).to_have_url(base+"/account")
    collection=buyer.request.get(base+"/api/v1/collections").json()[0]["slug"]
    paths="/ /shop /collections /search /cart /wishlist /checkout /account /account/profile /account/addresses /account/orders /account/security /account/reviews /account/returns /account/preferences /track-order /about /contact /faq /candle-care /fragrance-guide /shipping-policy /return-policy /privacy-policy /terms-and-conditions".split()
    paths.extend(["/collections/"+collection,"/products/"+product["slug"]])
    customer_count=visit(page,paths)
    buyer.close()
    print(f"Passed {admin_count} admin and {customer_count} customer routes.")

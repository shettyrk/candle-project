"""Run against the disposable seeded Compose environment used in CI."""
import os
import uuid
from pathlib import Path
from playwright.sync_api import expect, sync_playwright

base = os.environ.get("SMOKE_URL", "http://localhost:8080")
artifacts = Path(os.environ.get("SCREENSHOT_DIR", "artifacts/portals"))
artifacts.mkdir(parents=True, exist_ok=True)


def sign_in(page, path, email, password):
    page.goto(base + path)
    page.get_by_label("Email", exact=True).fill(email)
    page.get_by_label("Password", exact=True).fill(password)
    page.get_by_role("button", name="Sign in", exact=True).click()


with sync_playwright() as runner, runner.chromium.launch() as browser:
    for entry in ("/login?next=/checkout", "/admin/login"):
        context = browser.new_context()
        page = context.new_page()
        page.goto(base + "/admin/dashboard")
        expect(page).to_have_url(base + "/admin/login")
        sign_in(page, entry, os.environ["ADMIN_EMAIL"], os.environ["ADMIN_PASSWORD"])
        expect(page).to_have_url(base + "/admin/dashboard")
        expect(page.get_by_role("heading", name="Store overview")).to_be_visible()
        expect(page.get_by_role("link", name="Shopping bag")).to_have_count(0)
        expect(page.locator(".metrics h2").first).to_contain_text("₹")
        for width in (375, 768, 1024, 1440):
            page.set_viewport_size({"width": width, "height": 900})
            page.screenshot(path=artifacts / f"admin-dashboard-{width}.png")
        page.get_by_role("navigation", name="Administration").get_by_role("link", name="Products", exact=True).click()
        page.reload()
        expect(page.get_by_role("link", name="New product")).to_be_visible()
        page.get_by_role("button", name="Administrator menu").click()
        page.get_by_role("button", name="Log out").click()
        expect(page).to_have_url(base + "/admin/login")
        context.close()

    context = browser.new_context()
    page = context.new_page()
    email = f"portal-{uuid.uuid4()}@example.test"
    password = uuid.uuid4().hex
    page.goto(base + "/register")
    page.get_by_label("Name", exact=True).fill("Portal buyer")
    page.get_by_label("Email", exact=True).fill(email)
    page.get_by_label("Password", exact=True).fill(password)
    page.get_by_role("button", name="Register", exact=True).click()
    expect(page).to_have_url(base + "/account")
    page.get_by_role("button", name="Sign out").click()
    sign_in(page, "/login", email, password)
    expect(page).to_have_url(base + "/account")
    page.reload()
    expect(page.get_by_role("heading", name="Portal buyer’s account")).to_be_visible()
    expect(page.get_by_role("navigation", name="Administration")).to_have_count(0)
    page.screenshot(path=artifacts / "customer-account.png")
    page.goto(base + "/admin/dashboard")
    expect(page.get_by_role("heading", name="Access denied")).to_be_visible()
    native = context.request.post(base + "/api/v1/auth/login", data={"email": email, "password": password})
    assert native.ok
    response = context.request.get(base + "/api/v1/admin/dashboard", headers={"Authorization": "Bearer " + native.json()["accessToken"]})
    assert response.status == 403
    context.close()

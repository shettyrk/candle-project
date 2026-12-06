"""Exercise the shipping storefront through Chromium against disposable Compose data."""
import os
import uuid
from pathlib import Path
from playwright.sync_api import expect, sync_playwright

BASE = os.environ.get("SMOKE_URL", "http://localhost:8080")

def checkout(browser, width):
    context = browser.new_context(viewport={"width": width, "height": 900})
    page = context.new_page()
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    try:
        page.goto(BASE)
        directory = Path(os.environ.get("SCREENSHOT_DIR", "artifacts/portals"))
        directory.mkdir(parents=True, exist_ok=True)
        expect(page.get_by_role("link", name="Explore the collection")).to_be_visible()
        page.screenshot(path=directory / f"storefront-{width}.png")
        page.get_by_role("link", name="Explore the collection").click()
        card = page.locator(".product-card").filter(has_text="Amber Afterglow")
        card.get_by_role("button", name="Save to wishlist").click()
        expect(card.get_by_role("button", name="Remove from wishlist")).to_be_visible()
        card.get_by_role("link", name="Amber Afterglow", exact=True).last.click()
        expect(page.get_by_role("heading", name="Amber Afterglow")).to_be_visible()
        page.screenshot(path=directory / f"product-{width}.png")
        page.get_by_role("button", name="Add to bag", exact=True).click()
        expect(page.get_by_role("status").filter(has_text="Added to your bag")).to_be_visible()
        page.get_by_role("link", name="Shopping bag").click()
        page.get_by_role("textbox", name="Coupon code").fill("GLOW10")
        page.get_by_role("button", name="Apply", exact=True).click()
        expect(page.locator(".summary")).to_contain_text("119")
        page.get_by_role("link", name="Continue to checkout").click()
        form = page.locator("main form")
        form.get_by_label("Email", exact=True).fill(f"browser-{uuid.uuid4()}@example.test")
        for label, value in [
            ("Full name", "Browser buyer"), ("Phone", "9999999999"),
            ("Address line 1", "1 Studio Road"), ("City", "Pune"),
            ("State", "Maharashtra"), ("PIN code", "411001")
        ]:
            form.get_by_label(label, exact=True).fill(value)
        form.locator("select[name=payment]").select_option("COD")
        form.get_by_role("button", name="Place order").click()
        expect(page.get_by_role("heading", name="CONFIRMED")).to_be_visible()
        order_url = page.url
        page.reload()
        expect(page.get_by_role("heading", name="CONFIRMED")).to_be_visible()
        page.get_by_role("link", name="Shopping bag").click()
        expect(page.get_by_role("heading", name="Your bag is empty")).to_be_visible()
        assert "/orders/" in order_url and not errors, errors
    finally:
        context.close()

with sync_playwright() as client:
    with client.chromium.launch() as browser:
        for viewport in (1440, 390):
            checkout(browser, viewport)
print("Desktop and mobile-width browser checkouts passed.")

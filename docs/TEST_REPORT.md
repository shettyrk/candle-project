# Verification report

## Executed locally

| Check | Result | Evidence and scope |
| --- | --- | --- |
| Java runtime build | Passed | Java 21 compiled the application and assembled store.jar and its runtime dependency directory. |
| Maven default suite | 20 passed, 10 skipped | 30 discovered. The sandbox process could not start Testcontainers. |
| PostgreSQL workflow suite | 10 passed, zero skipped | The same test contract ran in a Maven container against isolated PostgreSQL 16 and Redis 7. A fresh database applied Flyway V1–V24. Covers role denial, token rotation, seeded catalog, personalized cart merge, idempotency, concurrent stock, signed captures, replay, late captures, partial-refund accounting, and campaign consent and reminder eligibility. |
| TypeScript and Vite | Passed | Type checking, optimized bundles and product-page metadata shell generation. |
| Frontend component and API tests | 10 passed | Eight Node/jsdom checks and two Vitest/React Testing Library checks cover forms, server totals, cart conflicts, initialized identity, route guards and admin layout isolation. |
| Playwright portal acceptance | Passed | Chromium exercised admin sign-in via both login URLs, account restoration, admin product navigation, sign-out, customer registration/login, account refresh, forbidden page and HTTP 403. |
| Playwright COD checkout | Passed | At widths 1440 and 390 Chromium saved a wishlist item, added it to the bag, applied GLOW10, entered an address, submitted an eligible COD order and reloaded the confirmation. |
| Management API acceptance | Passed | Real HTTP against Compose created a category and a two-variant draft, published it, placed and fulfilled a COD order, observed customer tracking, downloaded an invoice, exercised concurrent checkout of one available unit, scheduled a collection, edited a fragrance family, submitted and moderated a verified review and resolved a report. Further checks saved contact and announcement settings, read the updated public projection and restored the original settings. An admin added an internal order note and retrieved it. The customer order response omitted it. Financial and fulfillment filters matched the delivered COD order and excluded it for the incorrect payment state and an earlier date. |
| Local transactional mail | Delivery recorded | The disposable database contained sent outbox records using the local Mailpit service. External SMTP delivery was not exercised. |
| Public catalog timing | One sample | A request through disposable Nginx returned HTTP 200 in 0.161 s. This is a single local observation. |

## Acceptance scenarios

| Scenario | Status | Scope |
| --- | --- | --- |
| A. Admin sign-in | TESTED | Both entry points, protected redirect, layout isolation, database dashboard, refresh and logout. |
| B. Customer sign-in | TESTED | Register, sign out, sign in, restore customer session, reject admin access in UI and API. |
| C. Product publication | TESTED | Chromium created a category, uploaded two PNGs to local S3-compatible storage, created two variants and published the draft. Both original storefront URLs returned images. The browser also exercised SKU pricing, private cost and accessible image enlargement. Prices, quantities and draft visibility were checked. |
| D. Purchase | TESTED | Guest browser COD and authenticated HTTP COD, coupon calculation, order and inventory verification. |
| E. Fulfillment | TESTED | Manual carrier and tracking number, sequential processing and delivery, owned customer tracking and invoice. |
| F. Payment failure | BLOCKED | Merchant sandbox failure and subsequent retry need Razorpay test credentials and a reachable webhook origin. Local signature and reservation tests cover separate aspects. |
| G. Concurrent stock | TESTED | Two buyers competed for the last unit. Exactly one checkout succeeded, the other received a conflict. |
| H. Refund | BLOCKED | Signed-event fixtures verified accounting, replay and residual full-refund value in PostgreSQL. Provider submission and settlement need sandbox verification. |
| I. Persistence | TESTED | Restarted the disposable store on V23, including object storage. Counts remained 18 products, 18 users and 20 orders. The order-ID checksum, ₹28,274 order total, 366 stock units, 14 reserved units and 23 migration entries matched before and after restart. Local sandbox restrictions required invoking the Compose commands individually. |
| J. Navigation | PARTIALLY_IMPLEMENTED | Chromium visited 34 admin and 27 customer routes, checked main content, HTTP failures and page errors. The V24 run searched for an order, changed the sort, opened it, saved an internal note and verified it after reload. Button-by-button, keyboard and assistive-technology coverage remains incomplete. |

## Screenshots

Captured in Chromium against the disposable store. [Admin dashboard at 1440px](screenshots/admin-dashboard-1440.png), [1024px](screenshots/admin-dashboard-1024.png), [768px](screenshots/admin-dashboard-768.png), [375px](screenshots/admin-dashboard-375.png), [customer account](screenshots/customer-account.png), [desktop storefront](screenshots/storefront-1440.png), [mobile storefront](screenshots/storefront-390.png), [desktop product](screenshots/product-1440.png) and [mobile product](screenshots/product-390.png).

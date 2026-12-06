# Implementation plan

Work against the existing modular monolith. Preserve V1–V8 and historical order/payment snapshots. Apply additive migrations, validate role and cookie contracts first, and keep checkout pricing and authorization on the server.

| Phase | Deliverable |
| --- | --- |
| 0 | Map source, routes, contracts, migrations, security boundaries and release configuration. |
| 1–2 | Authoritative identity, refresh rotation, distinct route trees, role guards, redirect and refresh tests. |
| 3–5 | Date-filtered operations, product lifecycle, categorization, media and inventory controls. |
| 6–8 | Customer discovery, cart configuration, checkout snapshots, state transitions, shipping and refunds. |
| 9–10 | Account, moderation, editable content, marketing, notifications, security and SEO. |
| 11–12 | Run local suites and builds, exercise browser and container acceptance where available, document remaining gates. |

Current delivery and outstanding scope are tracked in FEATURE_MATRIX.md. TEST_REPORT.md distinguishes executed checks from checks awaiting infrastructure.

## Executed increments

- Traced and corrected the common login handler, browser token storage, identity initialization and nested admin shell. Added route and cookie regression tests.
- Added dedicated management navigation, database reports and period-filtered dashboard metrics. Reproduced a PostgreSQL report error and fixed it.
- Added draft publication, collection membership, editorial drafts, review moderation, inventory adjustments, order history, promotion eligibility and partial refunds using additive migrations.
- Exercised the Java and TypeScript builds, native and component suites, PostgreSQL and Redis workflow tests, and real HTTP and Chromium shopping and portal tests.
- Remaining feature and credential-dependent work is listed in FEATURE_MATRIX.md. Launch approval depends on the outstanding merchant, storage, mail and deployment checks.

- Added local object-storage acceptance, per-order gift snapshots and configurable gift-wrap charges. Added scheduled collections, independent tag and family membership, campaign consent, abandoned-cart reminders, customer review reporting and SKU merchandising fields. The feature matrix tracks validation separately.
- Added configurable studio branding and contact fields, stock/category/collection filters for administrators and a keyboard-dismissable product photo dialog.
- Extended order management with financial, fulfillment and order status filters, India-local inclusive date ranges, amount sorting, private attributed notes and transitions supplied by the fulfillment service. Admin details show gift instructions, the financial breakdown and the order timeline.

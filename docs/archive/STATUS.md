# Historical implementation baseline

This record describes the initial build. The current audit results and remaining work are maintained in [TEST_REPORT.md](../TEST_REPORT.md) and [FEATURE_MATRIX.md](../FEATURE_MATRIX.md).

# Implementation and verification checklist

| Phase | Repository deliverable | Verification |
| --- | --- | --- |
| Architecture and project structure | Modular Spring service, React app, diagram and deployment topology | Documented |
| Database | Versioned PostgreSQL migrations, sample products, variants, constraints, catalog view, delivery zones and stock ledger | Testcontainers exercise pending on Docker host |
| Backend | Identity, refresh rotation, account, catalog, reviews, wishlist, bag, coupons, checkout and fulfilment | Java compilation and focused unit tests |
| Storefront | Homepage, catalog filters, product details, guest/account checkout, account and policy pages | TypeScript and production build, component and form checks |
| Payments | Razorpay order API, raw-body HMAC, gateway capture validation, webhook deduplication and refund workflow | Signature and gateway HTTP contract tests passed. Merchant acceptance pending |
| Administration | Merchandise, uploads, orders, stock, customers, coupons, subscribers and configuration | Compiled. Browser-to-database exercise pending |
| Notifications | SMTP reset message and durable order-email outbox | Mailpit and production SMTP exercise pending |
| Deployment | Docker, Compose, Nginx, GitHub Actions and AWS runbook | Runtime distribution built. Container image execution pending |

## Local verification results

- **Frontend** — TypeScript and Vite produced the production bundle and product metadata shell. All five form, quantity-control, checkout summary and API client tests passed.
- **Backend** — The Java runtime distribution was assembled. Nineteen tests passed, covering authentication and reset, PostgreSQL-style identity mapping on H2, Spring Security HTTP boundaries, OpenAPI generation, pricing, signatures, gateway order recovery, inventory contention, rollback and settlement.
- **PostgreSQL and Redis** — Seven Testcontainers tests compiled and were skipped because the Docker daemon socket was inaccessible. These include checkout replay, concurrent reservation, personalization, and capture webhooks before and after expiration.
- **Deployment files** — Compose interpolation, workflow YAML and smoke-script syntax were checked. The sandbox denied local HTTP listener binding. Live Compose and browser runs, image publication and ECS rollout remain pending.
- **Packaging** — The runtime build used the available Maven dependency cache. The conventional Spring Boot fat-JAR packaging step requires Maven plugin dependencies unavailable in that cache.

## Release gates

- [x] Type-check and bundle the React production application.
- [x] Run frontend form, component, server-total and cart-client tests.
- [x] Compile Java 21 and assemble the backend runtime distribution.
- [x] Run backend pricing, token and HMAC tests.
- [ ] Execute PostgreSQL migrations, repository/API integration and concurrent checkout tests on a Docker-capable host.
- [ ] Run the full Compose smoke test and browser shopping flows on desktop and mobile.
- [ ] Complete Razorpay Test Mode checkout, webhook replay, timeout and refund acceptance with a merchant account.
- [ ] Verify S3 upload and delivery, transactional email, HTTPS ingress and backup restoration in staging.
- [ ] Approve merchant tax settings, shipping regions, inventory, business details and published policies.

Local execution lacked Docker socket access and outbound package resolution. The Testcontainers suite reports skipped cases here. CI treats skipped integration cases as failure. No live service, payment or deployment has been verified.

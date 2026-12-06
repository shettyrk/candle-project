# Application audit

## Baseline

The existing React SPA, Spring Boot monolith, V1–V8 PostgreSQL migrations, Jest-free Node component tests, Testcontainers tests, Playwright script, Nginx, Compose, CI and deployment documentation were inspected before editing. The workspace contains no accessible Git history. The inventory for this change uses pre-edit file checksums. No live customer records or secrets were inspected.

| Area | Finding at intake |
| --- | --- |
| Administrator login | The common login handler gives `next=/checkout` precedence over ADMIN. The `/admin/*` element is mounted inside the shopping shell. Admin tabs are local component state, so refresh and direct links lose the selected screen. |
| Authority | Spring maps database roles to ROLE_ADMIN correctly and checks account status on authenticated requests. The UI persists an entire login response in sessionStorage, trusts its role on reload, and lacks an authoritative identity initialization step. Bootstrap silently ignores an existing email. |
| Merchandise | Customer catalog filtering and variants exist. The admin reuses the active-only catalog projection, has no draft lifecycle, and cannot browse archived products. Categories double as collections. |
| Inventory | Reservation is atomic and guarded against overselling. Manual adjustments lack full actor, reason and before/after detail. Product metadata saves can overwrite stock from a stale editor. |
| Orders and money | Checkout uses BigDecimal, reservation and idempotency. One legacy status describes financial and shipping state. The initial refund table permits one refund per order. Gateway tests cover signatures and capture recovery. |
| Customer and content | Account functions share one URL. Public guides, policies, collection thumbnails and parts of the homepage are hardcoded. Review eligibility exists, moderation does not. |
| Operations | SQL-backed dashboard metrics exist with incomplete date and refund handling. Images have a protected upload endpoint but no media library. Notification, audit and profile management lack dedicated screens. |
| Release validation | Docker socket access and HTTP socket binding were denied in the audit environment. Previously reported tests are historical evidence. Current test results are recorded separately. |

## Defects reproduced during verification

The dashboard aggregation used an unquoted PostgreSQL date alias in an invalid position. Live administration returned HTTP 500 while mocked security tests passed. The query now aliases the order date explicitly. The real database dashboard endpoint and Chromium sign-in both passed after the correction.

A coupon checkout browser test relied on an exact accessible name for a nested select. The application now supplies an explicit payment label and the test selects the named form field. Both responsive checkout runs passed. The acceptance origin must match STORE_URL. A browser started on the internal container port received the expected cross-origin denial, and rerunning on the configured public origin passed.

## Changed files

Paths are relative to the repository and compared with the pre-audit checksum inventory.

### Created

- `backend/src/main/java/com/glowandwick/admin/Merchandising.java`
- `backend/src/main/java/com/glowandwick/admin/ReportDownloads.java`
- `backend/src/main/java/com/glowandwick/admin/Workspace.java`
- `backend/src/main/java/com/glowandwick/auth/SessionApi.java`
- `backend/src/main/java/com/glowandwick/config/RequestIdentity.java`
- `backend/src/main/java/com/glowandwick/newsletter/Marketing.java`
- `backend/src/main/java/com/glowandwick/payment/PartialRefunds.java`
- `backend/src/main/java/com/glowandwick/shipping/ManualShipping.java`
- `backend/src/main/java/com/glowandwick/shipping/ShippingProvider.java`
- `backend/src/main/resources/db/migration/V10__catalog_publication.sql`
- `backend/src/main/resources/db/migration/V11__editorial_and_moderation.sql`
- `backend/src/main/resources/db/migration/V12__inventory_and_order_history.sql`
- `backend/src/main/resources/db/migration/V13__promotion_eligibility.sql`
- `backend/src/main/resources/db/migration/V14__partial_refunds.sql`
- `backend/src/main/resources/db/migration/V15__product_specifications.sql`
- `backend/src/main/resources/db/migration/V16__order_state_projection.sql`
- `backend/src/main/resources/db/migration/V17__inquiry_management.sql`
- `backend/src/main/resources/db/migration/V18__order_gifts.sql`
- `backend/src/main/resources/db/migration/V19__marketing_consent.sql`
- `backend/src/main/resources/db/migration/V20__merchandise_taxonomy.sql`
- `backend/src/main/resources/db/migration/V21__review_reports.sql`
- `backend/src/main/resources/db/migration/V22__variant_merchandising.sql`
- `backend/src/main/resources/db/migration/V23__storefront_identity.sql`
- `backend/src/main/resources/db/migration/V24__order_support_notes.sql`
- `backend/src/main/resources/db/migration/V9__session_lookup.sql`
- `backend/src/test/java/com/glowandwick/ProvisionedStoreIT.java`
- `backend/src/test/java/com/glowandwick/StoreWorkflowContract.java`
- `backend/src/test/java/com/glowandwick/newsletter/MarketingAssertions.java`
- `compose.storage.yaml`
- `deploy/browser_navigation.py`
- `deploy/browser_portals.py`
- `deploy/browser_publication.py`
- `deploy/management_acceptance.py`
- `deploy/verify_persistence.py`
- `docs/API_DOCUMENTATION.md`
- `docs/APPLICATION_AUDIT.md`
- `docs/FEATURE_MATRIX.md`
- `docs/IMPLEMENTATION_PLAN.md`
- `docs/SECURITY.md`
- `docs/TEST_REPORT.md`
- `docs/screenshots/admin-dashboard-1024.png`
- `docs/screenshots/admin-dashboard-1440.png`
- `docs/screenshots/admin-dashboard-375.png`
- `docs/screenshots/admin-dashboard-768.png`
- `docs/screenshots/customer-account.png`
- `docs/screenshots/product-1440.png`
- `docs/screenshots/product-390.png`
- `docs/screenshots/storefront-1440.png`
- `docs/screenshots/storefront-390.png`
- `frontend/src/admin.css`
- `frontend/src/layouts/AdminLayout.tsx`
- `frontend/src/marketing.tsx`
- `frontend/src/routes/guards.tsx`
- `frontend/tests/portals.spec.tsx`

### Modified

- `.env.example`
- `.github/workflows/ci.yml`
- `README.md`
- `backend/Dockerfile`
- `backend/src/main/java/com/glowandwick/admin/ImageUpload.java`
- `backend/src/main/java/com/glowandwick/admin/Operations.java`
- `backend/src/main/java/com/glowandwick/admin/ProductManagement.java`
- `backend/src/main/java/com/glowandwick/auth/Auth.java`
- `backend/src/main/java/com/glowandwick/checkout/CheckoutModels.java`
- `backend/src/main/java/com/glowandwick/checkout/CheckoutOperations.java`
- `backend/src/main/java/com/glowandwick/checkout/CheckoutService.java`
- `backend/src/main/java/com/glowandwick/checkout/ShoppingApi.java`
- `backend/src/main/java/com/glowandwick/common/Storefront.java`
- `backend/src/main/java/com/glowandwick/config/Studio.java`
- `backend/src/main/java/com/glowandwick/order/Fulfilment.java`
- `backend/src/main/java/com/glowandwick/order/OrderStore.java`
- `backend/src/main/java/com/glowandwick/payment/Payments.java`
- `backend/src/main/java/com/glowandwick/product/Catalog.java`
- `backend/src/main/java/com/glowandwick/product/CatalogApi.java`
- `backend/src/main/java/com/glowandwick/security/SecurityConfig.java`
- `backend/src/main/java/com/glowandwick/security/Tokens.java`
- `backend/src/main/resources/application.yml`
- `backend/src/test/java/com/glowandwick/ApplicationHttpTest.java`
- `backend/src/test/java/com/glowandwick/StoreIntegrationTest.java`
- `backend/src/test/java/com/glowandwick/checkout/PricingTest.java`
- `deploy/browser_checkout.py`
- `deploy/nginx.conf`
- `docs/ARCHITECTURE.md`
- `docs/DEPLOYMENT.md`
- `docs/STATUS.md`
- `frontend/package-lock.json`
- `frontend/package.json`
- `frontend/src/admin.tsx`
- `frontend/src/api.ts`
- `frontend/src/main.tsx`
- `frontend/src/pages.tsx`
- `frontend/src/shop.tsx`
- `frontend/src/style.css`
- `frontend/src/types.ts`
- `frontend/tests/store.test.mjs`

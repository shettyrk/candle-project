# Architecture

The storefront and admin use the same origin and backend. React Router handles navigation, TanStack Query caches remote data, Zustand holds client session state, and React Hook Form and Zod support form handling. The browser supplies product identifiers, quantities, addresses and payment preferences. The server loads prices, applies coupon eligibility and computes shipping and tax before committing an order.

```mermaid
flowchart LR
  Browser --> Nginx
  Nginx --> Static[React assets]
  Nginx --> API[Spring Boot]
  API --> PG[(PostgreSQL)]
  API --> Redis[(Redis)]
  API --> S3
  API --> Razorpay
  Razorpay -->|signed webhook| Nginx
  API -->|order notifications| SMTP
```

Spring Data JPA manages identities. Parameterized JDBC repositories and transactional services perform catalog projections, inventory adjustments, checkout and payment writes. PostgreSQL constraints enforce ownership links, quantity bounds, uniqueness and monetary precision. Redis stores short-lived studio configuration and expiring rate-limit counters.

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : receives
    ROLES ||--o{ USER_ROLES : grants
    USERS ||--o{ AUTH_TOKENS : authenticates
    USERS ||--o{ ADDRESSES : saves
    CATEGORIES ||--o{ PRODUCTS : groups
    PRODUCTS ||--|{ PRODUCT_VARIANTS : offers
    PRODUCTS ||--|{ PRODUCT_IMAGES : depicts
    PRODUCT_VARIANTS ||--|| INVENTORY : stocks
    CARTS ||--o{ CART_ITEMS : contains
    PRODUCT_VARIANTS ||--o{ CART_ITEMS : selects
    WISHLISTS ||--o{ WISHLIST_ITEMS : saves
    PRODUCTS ||--o{ WISHLIST_ITEMS : appears
    USERS o|--o{ ORDERS : places
    ORDERS ||--|{ ORDER_ITEMS : snapshots
    PRODUCT_VARIANTS ||--o{ ORDER_ITEMS : supplies
    ORDERS ||--o| PAYMENTS : settles
    ORDERS ||--o| REFUNDS : reimburses
    ORDERS ||--o| SHIPMENTS : ships
    ORDERS ||--o{ ORDER_SUPPORT_NOTES : annotates
    ORDERS ||--o{ NOTIFICATIONS : generates
    ORDERS ||--o| COUPON_USAGE : redeems
    COUPONS ||--o{ COUPON_USAGE : discounts
    INVENTORY ||--o{ INVENTORY_TRANSACTIONS : tracks
    USERS ||--o{ REVIEWS : writes
    PRODUCTS ||--o{ REVIEWS : receives
    REVIEWS ||--o{ REVIEW_REPORTS : flags
    USERS ||--o{ REVIEW_REPORTS : submits
    ORDERS ||--o{ PARTIAL_REFUNDS : reimburses
    PRODUCTS ||--o{ COLLECTION_PRODUCTS : belongs
    COLLECTIONS ||--o{ COLLECTION_PRODUCTS : includes
    PRODUCTS ||--o{ PRODUCT_TERM_LINKS : carries
    PRODUCT_TERMS ||--o{ PRODUCT_TERM_LINKS : classifies
    MARKETING_CAMPAIGNS o|--o{ MARKETING_DELIVERIES : schedules
    NEWSLETTER_SUBSCRIBERS ||--o{ MARKETING_DELIVERIES : receives
```

## Checkout and inventory

The shipping and billing addresses, prices and line descriptions are snapshots on the order. The authenticated user ID or random guest capability scopes cart and order access. Sign-in merges the guest bag with the persistent account bag. Guest order access requires the originating browser's stored guest capability.

1. Lock the cart row and check the request key scoped to its owner. Reject a reused key with a different request body.
2. Read current product prices and serviceability. Lock the coupon row before checking global redemption limits.
3. Create the order, reserve all variants in variant-ID order and insert stock history in one transaction. Any failed line rolls the transaction back.
4. COD starts at CONFIRMED. An online order starts at PAYMENT_PENDING with a 20-minute reservation. Store the remote Razorpay order ID and amount before returning gateway details.
5. The callback verifies the HMAC against the stored gateway order and fetches the payment from Razorpay. Signed webhooks validate the raw body. Captured amount, currency and order association must agree before recording PAID.
6. Fulfilment proceeds through CONFIRMED, PROCESSING, SHIPPED, OUT_FOR_DELIVERY and DELIVERED. Shipping records the carrier and tracking number. Delivery decrements both on-hand and reserved inventory.
7. Cancellation and expiration release reservations. Captures received after cancellation enter the refund queue. Online refunds use a stable provider request identifier and await confirmation. COD reimbursement records an external payment reference.
8. Status updates insert an email outbox entry in the same transaction. The mail worker retries delivery with backoff. SMTP delivery is at least once.

The current store uses INR and Indian PIN codes. Expansion requires currency-specific pricing, country-specific address and tax rules, and a gateway that supports the intended settlement currencies.

Personalized candles have a customizable product record. Bag lines distinguish label text on otherwise identical variants. Checkout copies each inscription into its order line, and stock limits apply across all inscriptions for the same variant.

Nginx includes a server-generated metadata fragment in product HTML responses. Product titles, descriptions, canonical URLs, Open Graph fields and structured data are available to crawlers before React starts. Hashed JavaScript and CSS assets have a one-year cache lifetime.

## Portal, publication and settlement changes

React Router mounts CustomerLayout and AdminLayout on sibling branches. A shared session boundary completes identity restoration before route guards render. Admin screens are lazy-loaded, and management detail URLs survive browser refresh. The storefront and API share an origin through Nginx.

The catalog view supplies shared merchandise reads. Administrative reads project on-hand variant stock and include draft and archived products. Published storefront reads require active merchandise. Collections link products through a join table. Editorial pages retain separate draft and published values. Review queries and aggregate ratings filter publication status.

Checkout locks the owner cart and reuses an existing idempotency key only for the same request fingerprint. Inventory reservations are conditional updates. PostgreSQL records order transitions and snapshots new line-item SKUs and image references. Historical records without these snapshots retain their original data. The customer and administrator invoice paths share formatting while the customer path applies ownership validation.

The refund workflow serializes decisions on the order row. Delivered captured online orders allow a partial request below the remaining balance. Submission reuses the saved request ID. A verified event matches provider payment, refund and amount before changing financial reporting. An outstanding partial request blocks creation of a full refund. A subsequent full refund uses the remaining balance.

Dashboard date filters select the order creation cohort in Asia/Kolkata. Gross sales include captured online orders and delivered COD. Net sales deduct confirmed refunds associated with those orders. The average uses collected orders. Refunds processed later restate the original cohort. Stock indicators count variants and customer totals use the CUSTOMER role. These definitions describe operational reporting rather than a settlement-date accounting journal.

V16 exposes order, payment and fulfillment projections separately while preserving the original status for existing clients. V17 adds a typed customer inquiry and administrative follow-up. V18 persists wrapping service and gift-message snapshots. ManualShipping supplies delivery-zone checks to both the storefront and checkout. ReportDownloads exports merchandise, inventory and orders incrementally using server-side cursors.

V19 records consent, campaign scheduling and reminder deliveries. V20 links fragrance families and tags to products and applies the collection publication window in India. V21 stores review reports and their resolution timestamps. V22 separates private SKU costs from the public variant projection. SKU and price snapshots on historical orders remain intact.

V23 adds the public studio identity, contact, announcement and social fields. Changing studio settings invalidates its Redis entry. Checkout, administrative account data and order totals are read from authoritative database state.

## Browser routes

| Experience | Paths |
| --- | --- |
| Storefront | /, /shop, /search, /collections, /collections/:slug, /products/:slug, /wishlist, /cart, /checkout, /order-confirmation/:id, /orders/:id, /track-order |
| Customer identity | /login, /register, /forgot-password, /reset-password, /account, /account/profile, /account/addresses, /account/orders, /account/orders/:id, /account/security, /account/reviews, /account/returns, /account/preferences |
| Editorial and support | /about, /faq, /contact, /candle-care, /fragrance-guide, /shipping-policy, /return-policy, /privacy-policy, /terms-and-conditions, /newsletter/confirm, /newsletter/unsubscribe |
| Admin entry and reporting | /admin, /admin/login, /admin/dashboard, /admin/analytics, /admin/reports, /admin/notifications, /admin/audit-logs, /admin/profile |
| Admin merchandising | /admin/products, /admin/products/new, /admin/products/:id, /admin/products/:id/edit, /admin/categories, /admin/collections, /admin/media, /admin/inventory, /admin/inventory/adjustments |
| Admin operations | /admin/orders, /admin/orders/:id, /admin/payments, /admin/refunds, /admin/shipments, /admin/customers, /admin/customers/:id, /admin/reviews |
| Admin marketing and configuration | /admin/coupons, /admin/marketing, /admin/newsletter, /admin/content, /admin/settings, /admin/settings/general, /admin/settings/shipping, /admin/settings/payments, /admin/settings/taxes, /admin/settings/email, /admin/settings/security |


V24 stores internal order notes separately from customer order details. The fulfillment service supplies the admin screen with the same transitions it validates on writes.

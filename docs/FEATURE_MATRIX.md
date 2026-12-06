# Feature completion matrix

Status applies to the capability named in each row. TESTED requires executed evidence. IMPLEMENTED means code exists. PARTIALLY_IMPLEMENTED means part of the requested scope is missing or the test exercises only part of it. BLOCKED identifies an external test dependency. NOT_STARTED identifies absent functionality. An implementation status in one column does not certify another layer.

| Capability | Frontend | Backend | Database | Integration | Testing |
| --- | --- | --- | --- | --- | --- |
| Admin and customer identity, cookie rotation, session revocation, role guards | TESTED | TESTED | TESTED | TESTED | TESTED |
| Dedicated portals, reload, redirects and logout | TESTED | TESTED | TESTED | TESTED | TESTED |
| Operational metrics, trends, reporting periods | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Draft, publish, archive, variants, product editing and bulk publication | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Product imagery, reorder and primary selection | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | TESTED | PARTIALLY_IMPLEMENTED |
| Categories and collections | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Independent tag and fragrance-family taxonomy | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Stock adjustments, checkout reservations and exactly-once settlement | IMPLEMENTED | TESTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED |
| Catalog search, product details, related candles, wishlist and cart | IMPLEMENTED | IMPLEMENTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED |
| Coupon restrictions, discount calculation and redemption | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Checkout pricing, idempotency and COD | IMPLEMENTED | TESTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED |
| Provider order creation, callback and webhook verification | IMPLEMENTED | TESTED | TESTED | BLOCKED | PARTIALLY_IMPLEMENTED |
| Timeout, replay and late captures | IMPLEMENTED | TESTED | TESTED | TESTED | TESTED |
| Full and partial refunds | IMPLEMENTED | IMPLEMENTED | TESTED | BLOCKED | PARTIALLY_IMPLEMENTED |
| Admin order filters, private notes and allowed transitions | IMPLEMENTED | TESTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED |
| Manual shipment and tracking, fulfillment and order history | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Order invoices, packing slips and customer ownership | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Customer administration and support notes | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Customer profile, addresses, password changes, reviews and returns | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Verified purchase, reporting and review moderation | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Editable policies and guides, draft/publish editorial content | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Homepage, studio branding and transactional email templates | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Newsletter, gifting inquiries, campaign configuration and consent | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Abandoned-cart reminders | IMPLEMENTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Store settings, checkout options, delivery zones, taxes and payment flags | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Email outbox, retry and notifications | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| API contracts, request IDs, authorization and audit logs | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| SEO, product metadata, static caching and compressed assets | PARTIALLY_IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | PARTIALLY_IMPLEMENTED |
| Local Compose, persistent volumes, reverse proxy and Flyway | IMPLEMENTED | IMPLEMENTED | TESTED | TESTED | PARTIALLY_IMPLEMENTED |
| AWS rollout and external merchant, SMTP and S3 verification | IMPLEMENTED | IMPLEMENTED | IMPLEMENTED | BLOCKED | BLOCKED |

## Outstanding scope

Remaining work includes object-storage cleanup, full export and filter coverage, return logistics, comprehensive historical analytics, and verification of every notification and setting. Additional tax, invoice, communication and security configuration still needs implementation. Review images, accessible keyboard journeys and performance measurements need additional coverage. Staging verification remains open for production storage, sending email and Razorpay settlement. See TEST_REPORT.md for the executed acceptance scenarios.

# REST API guide

The application serves its runtime OpenAPI schema at `/v3/api-docs` and Swagger UI at `/swagger-ui/index.html`. Paths below are relative to `/api/v1`. Send JSON except for image uploads and signed webhook bodies.

| Capability | Contract |
| --- | --- |
| Authentication | POST /auth/register, /auth/login, /auth/refresh, /auth/logout, /auth/forgot-password, /auth/reset-password and /auth/change-password. GET /auth/me, GET /auth/sessions, DELETE /auth/sessions/{family}. |
| Browser sessions | Send X-Store-Client with value browser. Login supplies id, name, firstName, lastName, email, roles, role, accountStatus, accessToken, expiresIn and tokenType. Refresh returns a replacement access token and cookie. |
| Storefront | GET /studio, /categories, /collections, /content/{slug}, /products and /products/{key}. Product query supports q, category, collection, fragrance, waxType, rating, size, available, minPrice, maxPrice, sort, page and limit. |
| Shopping | GET /cart, POST /cart/items, PUT or DELETE /cart/items/{id}, POST /cart/merge. GET or POST /wishlist and DELETE /wishlist/{productId}. Send X-Guest-Token as a random UUID for guest ownership. |
| Checkout | POST /checkout/quote and /checkout/validate-coupon calculate current totals. POST /checkout with Idempotency-Key creates an order. GET /checkout/options and /shipping/check?pin= provide checkout configuration. |
| Payment gateway | POST /payments/create-order and /payments/verify require order ownership. POST /payments/webhook accepts original signed bytes, X-Razorpay-Signature and X-Razorpay-Event-Id. |
| Account | GET and PUT /account, GET and POST /account/addresses, DELETE /account/addresses/{id}, GET /account/reviews and /account/returns. GET /orders, /orders/{id} and /orders/{id}/invoice. POST /orders/{id}/refund requests reimbursement for a delivered order. |
| Analytics | GET /admin/dashboard and /admin/analytics support inclusive ISO local dates from and to. The default covers 30 days in India. |
| Catalog administration | GET or POST /admin/products, GET, PUT or DELETE /admin/products/{id}, POST /admin/products/publication with ids and status, POST /admin/images, category mutations under /admin/categories and collection CRUD under /admin/collections. |
| Inventory | GET /admin/inventory, GET /admin/inventory/history and POST /admin/inventory/adjustments with variantId, signed delta and reason. |
| Fulfillment | GET /admin/orders and /admin/orders/{id}. PUT /admin/orders/{id}/status enforces allowed transitions. GET invoice and packing-slip under the order. POST refund and cod-reimbursement under the order for eligible full refunds. |
| Partial refunds | POST /admin/orders/{id}/partial-refunds with amount, reason and an Idempotency-Key UUID. POST /admin/orders/{id}/partial-refunds/{refundId}/submit sends the saved request to Razorpay. Status is visible in both order details. |
| Workspace | GET /admin/search?q=, /admin/activity, /admin/payments, /admin/refunds, /admin/shipments, /admin/media, /admin/notifications, /admin/reviews and /admin/audit-logs. Report lists support zero-based page. |
| Content | GET /admin/content and PUT /admin/content/{slug} with title, body and publish. GET /content/{slug} reads the published copy. PUT /admin/reviews/{id} with status and reason moderates a review. |
| Customers and settings | GET /admin/customers, /admin/customers/{id}, /admin/customers/{id}/orders. PUT /admin/customers/{id} changes status and notes. Settings include /admin/settings, /admin/studio and /admin/coupons. Newsletter and contact writes use /newsletter and /contact. |

Product and order list responses use items and total. Some older administrative lists return arrays with fixed page sizes. Errors include HTTP 401 for missing credentials, 403 for insufficient authority, 409 for conflicting stock or state, and 422 for rejected promotion or serviceability rules. Response headers carry X-Request-ID for support.

GET /api/v1/media/{id}.png serves re-encoded product images when local same-origin object delivery is enabled. The reverse proxy maps the public /images/upload-{id}.png URL to this endpoint. Order responses expose orderStatus, financialStatus and fulfillmentStatus alongside the historical status field. Manual shipments accept a courier name, tracking number and optional HTTPS tracking URL.

Administrators can download CSV reports at GET /admin/exports/products, /admin/exports/orders and /admin/exports/inventory. Files stream through a read-only database cursor. Inquiry submissions accept GENERAL, ORDER_SUPPORT, WEDDING, CORPORATE or BULK in the topic field. PUT /admin/messages/{id} updates the inquiry's status and support notes.

Checkout accepts giftWrap and an optional giftMessage of up to 300 characters. The cart and quote endpoints accept giftWrap and return giftWrapFee. The configured fee is included in the taxable base and captured on the order. Invoices show the fee and packing slips carry the gift instructions.

POST /newsletter requests a confirmation email. POST /newsletter/confirm and /newsletter/unsubscribe consume a token from the email link. GET and PUT /account/preferences manage the authenticated customer's subscription and reminder choices. GET and POST /admin/campaigns and PUT /admin/campaigns/{id} manage scheduled campaigns before queuing.

GET /admin/categories includes hidden categories. Category writes accept description, image, displayOrder and active. Collection writes support banner, startsOn, endsOn and featured. Public collection discovery uses publication dates in India. GET and POST /admin/terms and PUT and DELETE /admin/terms/{id} manage a FAMILY or TAG and associated product IDs.

POST /products/{id}/reviews accepts a title, rating and comment from an eligible buyer. POST /reviews/{id}/reports accepts a reason for a published review written by another buyer. Moderation resolves open reports. Administrator product detail includes unit cost and the low-stock threshold. Public variants expose SKU, size, weight, image and original price.

GET /studio publishes selected branding and contact fields. PUT /admin/studio accepts optional contactEmail, contactPhone, businessAddress, logoUrl, instagramUrl, footerCopy and announcement alongside the existing hero and transactional template fields. The public projection excludes email templates.

Admin product lists support category, collection, q, status, sort and stock. Stock accepts AVAILABLE, LOW or OUT. LOW finds products with a positive available variant quantity at or below that SKU's threshold.

GET /admin/orders supports q (order ID, email, shipping name or phone), orderStatus, paymentStatus, fulfillmentStatus, inclusive from and to dates in India, sort and zero-based page. Sort accepts newest, oldest, total-asc and total-desc. The original status parameter remains available. GET /admin/orders/{id} returns allowedTransitions and private supportNotes. POST /admin/orders/{id}/notes adds an attributed internal note of up to 1,500 characters. Customer order representations omit support notes.

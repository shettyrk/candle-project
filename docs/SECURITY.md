# Security boundaries

The Spring Security filter protects every path under `/api/v1/admin/**` with `ROLE_ADMIN`. Authentication loads authorities and account status from the database. Public registration assigns CUSTOMER. Updating a customer cannot grant roles or deactivate an administrator. Administrative initialization uses a new email and an environment-supplied password of at least 14 characters. The bootstrap skips existing accounts.

Browser login returns a signed 15-minute bearer token and identity metadata. The browser keeps the bearer in memory and sends it in Authorization. The opaque refresh credential is hashed in PostgreSQL and set as an HttpOnly, host-only, SameSite=Strict cookie scoped to `/api/v1/auth`. HTTPS STORE_URL enables Secure. Browser session requests use the X-Store-Client header. Cookie refresh and logout require this header. CORS permits the configured store origin. Native clients retain the token-body contract.

Refresh consumes a token under a row lock. Replay revokes its family. Logout revokes the family, and a family identifier in newly issued access tokens permits immediate revocation. Password changes increment the account security version and invalidate refresh credentials. Previously issued access tokens without a family identifier retain their original short lifetime. A local storage hint triggers session restoration. The role guard waits for refresh and the authenticated current-user response.

Order, invoice, return, address and wishlist access is scoped by user or guest capability. Guest order access requires the original browser's random guest identifier. Monetary values, promotions and inventory are resolved server-side. Online payment evidence is checked by the backend. Processed refunds are recognized through the signed provider webhook or the explicit COD reimbursement workflow. Secret keys and card details are excluded from management APIs.

Administrative mutations are logged with their path, actor and method. Request correlation IDs are generated per request and included in the response and application log context. Authentication and selected public writes use Redis rate limiting. Keep Redis and PostgreSQL private, forward requests through the trusted proxy, and use HTTPS in staging and production. Development Mailpit can display reset links and must remain private.

## Verification limits

MockMvc exercises database-authoritative roles, browser-cookie rotation, current identity, header enforcement, logout revocation and customer denial. Testcontainers and real browser acceptance require the infrastructure described in TEST_REPORT.md. Cross-browser SameSite behavior, production ingress headers, merchant webhooks and object-storage permissions require staging verification.

Newsletter confirmation and unsubscribe capabilities travel in URL fragments. Delivery workers check current consent again before sending. Campaign and reminder mail requires explicit configuration. A process crash after SMTP acceptance but before the database commit may cause a duplicate delivery. SKU cost is returned only by the administrative catalog projection.

Internal order notes are stored under a foreign key to both the order and its administrator. The note endpoint and enriched order detail require the administrator role. Customer order reads use the ownership-scoped query and a separate response projection. State changes validate the current locked order against the service's transition list.

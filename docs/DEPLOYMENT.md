# Deployment and operations

## AWS topology

Run the two container images on ECS with a public HTTPS load balancer, private RDS PostgreSQL and private ElastiCache Redis. Use S3 with a CloudFront image origin for product uploads. Run Nginx and the API on an internal network that resolves the backend service as `backend`, or change its upstream to the ECS Service Connect name. Route browser traffic through Nginx. Keep the API, databases and Redis inaccessible from the public internet.

Set `DATABASE_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT` and `REDIS_PASSWORD` from the deployment environment. Enable TLS for managed Redis through `SPRING_DATA_REDIS_SSL_ENABLED=true` and use certificate-verifying JDBC SSL settings for RDS. Set `STORE_URL` to the HTTPS storefront origin. The Compose Mailpit service is for local development.

Use Secrets Manager for JWT, database, Redis, SMTP, Razorpay and S3 secrets. Restrict the upload credential to the chosen bucket's product prefix and enable bucket public-access blocking. Allow CloudFront origin access to read images. Check the configured image URL after an upload. Use a verified transactional email sender with SPF, DKIM and DMARC configured for its domain.

## Migrations and releases

1. Back up RDS and verify point-in-time recovery. Restore a recent backup into staging before applying a release that changes existing records.
2. Build and test the release SHA. The CI workflow exercises migrations on fresh PostgreSQL, runs application tests and submits a COD checkout against Compose. Version tags publish immutable SHA-tagged frontend and backend images to GHCR. Replicate the images to ECR if required by the ECS deployment.
3. Apply new numbered Flyway migrations by starting one backend instance. Flyway records migration versions and checksums. Preserve previously applied migrations. Use additive schema changes for rolling upgrades and defer destructive cleanup until every old task has drained.
4. Check readiness, deploy the remaining tasks, and shift load-balancer traffic. Roll back to the preceding image pair only when its schema remains compatible. Restore into a separate database for a destructive migration recovery.
5. Configure shipping zones, tax, pricing and enabled delivery methods. Replace sample merchandise, verify inventory, set business contact details and approve store policies before taking live orders.
6. Exercise registration, reset email, cart merge, COD, sandbox capture, duplicate webhook, cancellation, shipment, delivery and refund in staging. Confirm the order, inventory ledger, mailbox and gateway dashboard agree.
7. Replace test keys with live merchant credentials and a distinct live webhook secret only after staging sign-off.

## Payment acceptance

Configure automatic capture. Subscribe the merchant account's webhook to `https://YOUR_HOST/api/v1/payments/webhook`. Use an HTTPS origin reachable from Razorpay. Retry an identical captured event and confirm that it updates the order once. Test a delayed capture after reservation expiry and confirm it enters the refund queue. Validate Razorpay-hosted UPI, card and net-banking options available to the account. Test a refund through its final webhook before enabling real payments. [Razorpay checkout integration](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/) and [webhook validation](https://razorpay.com/docs/webhooks/validate-test/).

## Health, monitoring and recovery

Use `/actuator/health/readiness` and `/actuator/health/liveness` for orchestration. Check `/actuator/health` for dependency health and a read-only product lookup for catalog availability. Collect container stdout in CloudWatch, restrict access and set retention. Do not log bearer tokens, webhook secrets, reset tokens or complete address payloads. Restrict Swagger endpoints to the intended audience at the ingress.

Alert on HTTP 5xx rates, repeated gateway failures, failed mail delivery, expired reservations and growing refund queues. Inspect outstanding work with these PostgreSQL queries.

```sql
select count(*) from orders where status='PAYMENT_PENDING' and expires_at < now();
select count(*) from notifications where sent_at is null and attempts >= 5;
select status,count(*) from refunds group by status;
select variant_id,stock,reserved from inventory where stock-reserved < 5;
```

Keep the database and image bucket versioned and backed up. Reconcile order, capture and refund IDs against merchant reports during incident recovery. A payment provider timeout can leave a remote operation whose response never reached the application. Review the remote receipt and attempt history before issuing a manual charge or refund. Use a separate staging account and separate credentials for these exercises.

## ECS release workflow

The manual ECS workflow promotes images published by the tagged release job. Prepare two ECS services using rolling deployments. Name their application containers `backend` and `frontend`, configure Service Connect discovery for `backend:8080`, and provision immutable-tag ECR repositories named `<ECR_PREFIX>-backend` and `<ECR_PREFIX>-frontend`. The task definitions own networking, health checks, log configuration and runtime secrets. Enable the ECS deployment circuit breaker with rollback.

Configure the GitHub environment variables `AWS_REGION`, `AWS_DEPLOY_ROLE`, `ECS_CLUSTER`, `ECR_PREFIX`, `BACKEND_SERVICE` and `FRONTEND_SERVICE`. Restrict the role's GitHub OIDC trust to the expected repository and environment, and scope ECS, ECR and PassRole permissions to those resources. Dispatch the workflow with the published 40-character commit SHA. It resolves image digests, registers revisions of the existing task definitions and waits for each service to stabilize before proceeding.

## Portal rollout and recovery

Set ADMIN_EMAIL to a fresh administrator address and ADMIN_PASSWORD to a generated password of at least 14 characters. Start the services with `docker compose up --build -d`. Open `/admin/login` or sign in through the storefront. Clear bootstrap variables after the account exists. Registration at `/register` creates a customer. Use the HTTPS public origin as STORE_URL for secure refresh cookies.

The publication constraint introduced in V10 requires product writers to update status and active together. Stop catalog writes from earlier application versions before switching traffic. Back up PostgreSQL before migrating. For local Compose, use a private backup directory and run the following against the intended project.

```sh
docker compose exec -T postgres sh -c 'pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > glow.dump
docker compose exec -T postgres sh -c 'createdb -U "$POSTGRES_USER" glow_restore_check'
docker compose exec -T postgres sh -c 'pg_restore --exit-on-error -U "$POSTGRES_USER" -d glow_restore_check' < glow.dump
```

Use a fresh restore database name for each drill. Verify Flyway history, order totals, payment references and inventory counts in the restored database. Retain the working database while validating rollback. For an incompatible release, restore a separate instance, reconcile payments received after the backup and switch the application connection only after validation.

The CI portal scenario provisions an ephemeral administrator, exercises both login entry points, reloads protected pages and captures four dashboard widths plus a customer account screenshot. Fetch successful workflow artifacts from GitHub Actions. Local Chromium captures and executed scenarios are linked in TEST_REPORT.md.

### Local image storage

For a private, disposable S3-compatible service set separate local S3_ACCESS_KEY, S3_SECRET_KEY and S3_BUCKET values. Run `docker compose -f compose.yaml -f compose.storage.yaml up --build -d`. The overlay provisions a private SeaweedFS bucket and serves uploaded PNGs through the same-origin image endpoint. Production can continue using S3_ENDPOINT and an HTTPS IMAGE_BASE_URL for CDN delivery.

Local marketing delivery is disabled by default. For a Mailpit test, configure MARKETING_MAIL_ENABLED=true with the SMTP host pointed at the private Mailpit service. Campaigns require confirmed subscriptions and abandoned-cart reminders require additional consent. External delivery requires verified sender credentials.

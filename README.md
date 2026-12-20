# Glow & Wick

A React and Spring Boot storefront for an Indian candle studio. PostgreSQL is the source of truth for the catalog, prices, cart, order snapshots and inventory reservations. The included collection has nine sample products, including a personalized label candle. All checkout amounts are calculated by the server in INR.

## Start locally

Install Docker Engine with Compose v2. From the repository root, initialize a local environment with three independently generated secrets.

```sh
cp .env.example .env
chmod 600 .env
for key in DB_PASSWORD REDIS_PASSWORD JWT_SECRET; do
  sed -i "s/^$key=$/$key=$(openssl rand -hex 32)/" .env
done
```

To use the dashboard, set `ADMIN_EMAIL` and an `ADMIN_PASSWORD` of at least 14 characters in `.env` before starting. The bootstrap creates an administrator only for a new email address. Remove the bootstrap password from the environment after the first launch.

```sh
docker compose up -d --build --wait
docker compose ps
```

Open [the store](http://localhost:8080), [admin dashboard](http://localhost:8080/admin), [Swagger UI](http://localhost:8080/swagger-ui/index.html), [OpenAPI JSON](http://localhost:8080/v3/api-docs), or [Mailpit inbox](http://localhost:8025). Flyway applies migrations on startup. PostgreSQL and Redis use named volumes. Use `docker compose down` to stop the stack while retaining data.

Cash on delivery is enabled in the sample configuration. A fresh store applies a ₹79 standard delivery charge below ₹1,499 and a ₹149 express charge. The initial tax rate is zero. Configure merchant-approved rates before accepting orders. Try the seeded coupon `GLOW10` on a subtotal of at least ₹999. It gives a 10% discount capped at ₹300.

## Project structure

| Directory | Contents |
| --- | --- |
| `backend/src/main/java/com/glowandwick` | Identity, catalog, cart, pricing, orders, inventory, payments, notifications and administration |
| `backend/src/main/resources/db/migration` | Ordered PostgreSQL migrations, catalog seed and read model |
| `frontend/src` | Storefront, account, checkout and admin React routes, API client and validation |
| `frontend/public/images` | Local optimized WebP studio imagery and product details |
| `deploy` | Nginx, the Oracle deployment agent, the go-live preflight, and HTTP/browser acceptance scripts |
| `.github/workflows` | CI, image releases and manual ECS rollout (see [CI/CD](#cicd)) |
| `docs` | Architecture, rollout instructions and verification checklist |

## Development

Use Java 21, Maven 3.9 and Node 24. While developing against a separately running PostgreSQL and Redis, export the variables in `.env`, set `DATABASE_URL` to a JDBC PostgreSQL URL and set `REDIS_HOST` and `SMTP_HOST` to the addresses reachable from the JVM. Run `mvn -f backend/pom.xml spring-boot:run`. In `frontend`, run `npm ci` and `npm run dev`. Vite proxies API traffic to port 8080. Browser code uses relative paths.

```sh
make env          # create .env with generated secrets
make up           # build and start the full stack
make test         # backend + frontend tests
make build        # backend runtime + frontend bundle
make format       # auto-format Java and frontend code
make help         # list all targets
```

The runtime script produces `backend/target/runtime/store.jar` and its runtime dependencies in `lib/`. The backend Dockerfile uses this distribution. Run it with `java -cp 'backend/target/runtime/store.jar:backend/target/runtime/lib/*' com.glowandwick.Store`.

The integration suite starts PostgreSQL and Redis with Testcontainers. CI requires the database suite to execute. On a **disposable seeded Compose store**, `python3 deploy/smoke.py` submits a real COD order, reserves a product and checks idempotent retry. Verification results and outstanding release checks are in [the test report](docs/TEST_REPORT.md). Historical planning and audit notes are kept in [`docs/archive`](docs/archive).

Deploy to a single Oracle Cloud instance with the [OCI setup and recovery guide](docs/ORACLE_DEPLOYMENT.md). Before taking real orders, follow the [go-live checklist](docs/GO_LIVE.md) and run `python3 deploy/preflight.py --env /opt/glow/.env --origin https://your-domain --razorpay`.

## CI/CD

| Workflow | Trigger | What it does |
| --- | --- | --- |
| [`ci.yml`](.github/workflows/ci.yml) | Pull requests, pushes to `main`, `v*` tags | Runs backend tests (PostgreSQL + Redis service containers) and frontend tests/build in parallel. It then starts the Compose stack and runs the smoke, browser and persistence acceptance suites. On `main` it packages the verified source as `oracle-<sha>` for the Oracle VM agent. |
| [`release.yml`](.github/workflows/release.yml) | A successful `ci.yml` run for a push | Publishes `ghcr.io/<owner>/<repo>-backend` and `-frontend` images tagged `<sha>`. `main` also moves `:main`, and a `vX.Y.Z` tag also publishes `:vX.Y.Z` and `:latest`. |
| [`deploy-aws.yml`](.github/workflows/deploy-aws.yml) | Manual | Promotes a published `<sha>` image pair to ECR and rolls out the ECS services in a GitHub environment. |

Dependabot opens weekly grouped updates for Maven, npm, Docker base images and Actions. To cut a release, tag a verified commit: `git tag v1.2.3 && git push origin v1.2.3`. For automatic Oracle rollouts of `main`, follow [the Oracle CI/CD setup](docs/ORACLE_CICD.md).

## Integrations

| Integration | Configuration |
| --- | --- |
| Razorpay | Set the test key ID, test key secret and a separate webhook secret. Configure automatic capture and the public HTTPS webhook path `/api/v1/payments/webhook`. Subscribe to `payment.captured`, `payment.failed`, `order.paid`, `refund.processed` and `refund.failed`. The hosted checkout exposes methods enabled on the merchant account. |
| SMTP | Local mail goes to Mailpit. Supply a verified sender, host, port, authentication and TLS options for production. |
| S3 | Configure an S3 bucket, endpoint, scoped access credentials and an HTTPS image delivery base URL. The upload endpoint decodes and re-encodes JPEG or PNG input and writes a generated object key. Seeded photography ships with the frontend. |
| Public URL | Set `STORE_URL` to the storefront origin for CORS, reset links and the sitemap. Terminate HTTPS at the load balancer. |

Read [the architecture](docs/ARCHITECTURE.md) and [production deployment guide](docs/DEPLOYMENT.md) for service boundaries, order transitions and operational checks.

## Application audit

The dedicated administrator login is at [administrator sign in](http://localhost:8080/admin/login). Customers can create their own account at [registration](http://localhost:8080/register). No fixed demo password is seeded. Runtime capabilities, verification results and remaining release gates are recorded in [the feature matrix](docs/FEATURE_MATRIX.md), [test report](docs/TEST_REPORT.md), [security guide](docs/SECURITY.md) and [API guide](docs/API_DOCUMENTATION.md).

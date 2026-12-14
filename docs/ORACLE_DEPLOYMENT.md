# Deploy Glow & Wick on an Oracle Cloud instance

This runbook targets one **OCI Compute VM running Ubuntu 24.04 LTS**, a domain you control, and a public IPv4 address. It builds the application on the VM. Caddy accepts HTTPS and sends requests to the storefront on loopback. The storefront's Nginx serves React and routes API calls to Spring Boot. PostgreSQL 16 and Redis 7 use Docker volumes on the VM. Product uploads go to a private OCI Object Storage bucket. A VM outage takes the store offline until you recover it.

## 1. Check the instance and network

In **Compute → Instances**, open your instance and note its public IPv4, image, shape, and attached VNIC. For a new VM, select Ubuntu 24.04, upload your SSH **public** key, and attach the VM to a public subnet. A practical starting estimate for building both images locally is 2 OCPUs, 8 GB RAM and 50 GB disk. Check available capacity and charges in your tenancy. The commands below assume a dedicated VM with ports 80, 443 and 8080 available.

In the subnet's route table, check that `0.0.0.0/0` targets an enabled internet gateway. Attach a network security group to the VNIC or edit the subnet security list. Configure these **stateful TCP ingress** rules with any source port. Inspect both sets of rules because an existing broad allow also grants access. [OCI internet gateway and routing](https://docs.oracle.com/en-us/iaas/Content/Network/Tasks/managingIGs.htm)

| Source CIDR | Destination port | Purpose |
| --- | --- | --- |
| Your admin public IPv4 followed by /32, or your VPN's admin CIDR | 22 | SSH |
| 0.0.0.0/0 | 80 | HTTPS redirect and certificate validation |
| 0.0.0.0/0 | 443 | Storefront, API and payment webhooks |

Keep 8080, 8025, 5432 and 6379 private. Allow outbound DNS, package and image downloads, HTTPS for certificates, object storage and payments, and your SMTP provider's submission port. Point a DNS **A** record such as `shop.example.com` at the VM's public IPv4. A reserved IP simplifies VM replacement. Publish an AAAA record only if IPv6 works end to end.

On your **workstation**, set these values and connect. Keep the private key on your workstation.

```bash
KEY="$HOME/.ssh/oci_store"
VM=203.0.113.10       # replace with the instance public IP
chmod 600 "$KEY"
ssh -i "$KEY" "ubuntu@$VM"
```

On the **VM**, check the OS, architecture, resources, port use and firewall.

```bash
cat /etc/os-release
uname -m
free -h
df -h /
sudo ss -lntp
sudo iptables -S INPUT
```

On a fresh OCI Ubuntu image using persistent iptables with an INPUT reject rule, add the web ports before the reject and save the rules **before installing Docker**. Keep the current SSH session open and confirm a second session connects. On a host with an existing firewall manager, add the same two ports through that manager and preserve its SSH and OCI platform rules.

```bash
sudo apt-get update
sudo apt-get install -y iptables-persistent
for port in 80 443; do
  sudo iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null ||
    sudo iptables -I INPUT 1 -p tcp --dport "$port" -j ACCEPT
done
sudo netfilter-persistent save
```

## 2. Install Docker and copy the release

On fresh Ubuntu, install Docker Engine with Buildx and the Compose plugin. On an existing Docker host, check the versions first. Use Docker's package migration instructions if the host runs conflicting distribution packages. [Docker Engine for Ubuntu](https://docs.docker.com/engine/install/ubuntu/)

```bash
sudo apt-get install -y ca-certificates curl rsync openssl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu noble stable" |
  sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo docker compose version
sudo install -d -m 750 -o ubuntu -g ubuntu /opt/glow
```

On an Ampere A1 VM, `uname -m` prints `aarch64`. Check that each base image offers `linux/arm64` before building (x86 VMs use `linux/amd64`). If a tag lacks your architecture, choose an x86 VM or validate an architecture-compatible base image in staging.

```bash
for img in maven:3.9-eclipse-temurin-21 eclipse-temurin:21-jre-alpine node:24-alpine nginxinc/nginx-unprivileged:stable-alpine postgres:16-alpine redis:7-alpine caddy:2-alpine; do
  echo "$img"
  sudo docker buildx imagetools inspect "$img" | awk '/Platform:/ {print $2}'
done
```

On the **workstation**, from the project root, upload the build inputs. Set `KEY` and `VM` as in step 1 in this terminal. This copies the environment template and preserves the executable bit on the backend build script. Record the release commit or keep a copy of these source files for rollback.

```bash
rsync -az -e "ssh -i '$KEY'" --exclude=node_modules --exclude=dist --exclude=target \
  backend frontend deploy compose.yaml .env.example .dockerignore "ubuntu@$VM:/opt/glow/"
```

## 3. Configure the store and integrations

On the **VM**, start with a fresh environment file on first install. Use a password manager for the admin and provider credentials. The loop generates separate secrets locally without printing them. Keep these values across restarts and upgrades.

```bash
cd /opt/glow
umask 077
if [ ! -e .env ]; then
  cp .env.example .env
  for name in DB_PASSWORD REDIS_PASSWORD JWT_SECRET; do
    sed -i "s/^$name=.*/$name=$(openssl rand -hex 32)/" .env
  done
fi
chmod 600 .env
nano .env
```

| Variables | Values for this deployment |
| --- | --- |
| `STORE_URL`, `STORE_PORT` | Full HTTPS origin, e.g. `https://shop.example.com` with no trailing slash, and `8080`. Keep the default loopback binding. |
| `DB_USER`, `DB_PASSWORD`, `REDIS_PASSWORD`, `JWT_SECRET` | Keep `glow` and the generated secrets. Compose supplies the internal database and Redis addresses. PostgreSQL sets the role password on first volume initialization. Later password changes require changing the database role as well. |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | A fresh email address and a generated password of at least 14 characters. Bootstrap creates the administrator on first start if that address is unused. |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_TLS`, `MAIL_FROM` | Use a verified sender and its provider's SMTP submission credentials. For STARTTLS submission, typically port 587 with both flags `true`. Configure the provider's DNS authentication records and test a password reset. |
| `MARKETING_MAIL_ENABLED` | Leave `false` until the sender and opt-in flow have been tested. |
| `S3_ENDPOINT`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_BUCKET`, `IMAGE_BASE_URL` | Set as described below for product uploads. The bundled catalog photos work immediately. |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Use test-mode credentials and a separate webhook signing secret to validate prepaid checkout. Leave blank for a COD-only deployment and verify COD eligibility in your delivery zones. |

In Compose environment files, single-quote literal provider secrets containing dollar signs or spaces. Keep the file out of source control and backups accessible only to authorized operators.

**Product uploads.** In your OCI **home region**, open Object Storage, create a private Standard bucket, enable versioning, and record its name and tenancy namespace. Create a dedicated IAM user/group for the app. Grant bucket metadata lookup and object read/write access scoped to that bucket. For example, adapt these IAM policy statements to your identity domain, group, compartment and bucket.

```text
Allow group 'Default'/'StoreUploads' to read buckets in compartment Store where target.bucket.name='glow-images'
Allow group 'Default'/'StoreUploads' to manage objects in compartment Store where all {target.bucket.name='glow-images', any {request.permission='OBJECT_CREATE', request.permission='OBJECT_OVERWRITE', request.permission='OBJECT_READ'}}
```

Generate a **Customer secret key** for that user and save both its access key and secret. Set `S3_ENDPOINT` to the regional **path-style** S3 compatibility endpoint for your namespace, `S3_BUCKET` to the bucket name, and `IMAGE_BASE_URL=/images`. Copy the key pair into `S3_ACCESS_KEY` and `S3_SECRET_KEY`. The backend uses a MinIO client without an explicit region setting, hence the home-region choice. It serves uploads through the storefront and reads keys under `products/`. [OCI S3 compatibility, endpoint format and credentials](https://docs.oracle.com/en-us/iaas/Content/Object/Tasks/s3compatibleapi.htm)

**Prepaid checkout.** In Razorpay configure automatic capture. Create a webhook at `https://shop.example.com/api/v1/payments/webhook` using your actual domain and the same signing secret as the backend. Subscribe to `payment.captured`, `payment.failed`, `order.paid`, `refund.processed` and `refund.failed`. Use separate live keys and a live webhook after a successful test payment and refund. [Project payment acceptance procedure](DEPLOYMENT.md#payment-acceptance)

## 4. Start the private stack and enable HTTPS

Run the following in `/opt/glow` on the VM. Enter your actual DNS hostname. The Compose override starts Caddy on the host network, persists its certificates and makes Mailpit opt-in. Caddy overwrites the forwarding headers at the public edge. A server-specific copy of the frontend Nginx config passes them through to Spring so that authentication rate limits see the visitor's address. This configuration assumes Caddy is the only public entry point.

```bash
cd /opt/glow
read -rp 'Public storefront hostname: ' STORE_HOST
cat > Caddyfile <<EOF_CADDY
$STORE_HOST {
    @private path /actuator* /swagger-ui* /v3/api-docs*
    respond @private 404
    reverse_proxy 127.0.0.1:8080 {
        header_up X-Forwarded-For {remote_host}
        header_up X-Forwarded-Proto https
        header_up -Forwarded
    }
}
EOF_CADDY
sed -e 's/X-Forwarded-For \$remote_addr/X-Forwarded-For $http_x_forwarded_for/' \
    -e 's/X-Forwarded-Proto \$scheme/X-Forwarded-Proto $http_x_forwarded_proto/' \
    deploy/nginx.conf > nginx.oci.conf
cat > compose.override.yaml <<'YAML'
services:
  mail:
    profiles: [development]
  frontend:
    volumes:
      - ./nginx.oci.conf:/etc/nginx/conf.d/default.conf:ro
  edge:
    image: caddy:2-alpine
    network_mode: host
    restart: unless-stopped
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy-data:/data
      - caddy-config:/config
volumes:
  caddy-data:
  caddy-config:
YAML
chmod 644 nginx.oci.conf Caddyfile
sudo docker compose config --quiet
sudo docker compose build backend frontend
sudo docker compose up -d --wait postgres redis backend frontend
curl -fsS http://127.0.0.1:8080/actuator/health/readiness
sudo docker compose run --rm --no-deps edge caddy validate --config /etc/caddy/Caddyfile
sudo docker compose up -d edge
sudo docker compose ps
```

Expect readiness to return `UP`. Flyway creates and migrates the schema automatically. With DNS resolving and TCP 80/443 reachable, Caddy obtains and renews the certificate. Keep its data volume across upgrades. [Caddy automatic HTTPS](https://caddyserver.com/docs/automatic-https)

## 5. Verify from outside the VM

Run these on the **workstation**. Expect an HTTP redirect to HTTPS, a successful storefront response and JSON from the catalog. The public health endpoint should return 404 under the edge configuration above.

```bash
STORE_HOST=shop.example.com     # replace
curl -sSI "http://$STORE_HOST/"
curl -fsSI "https://$STORE_HOST/"
curl -fsS "https://$STORE_HOST/api/v1/products" | python3 -m json.tool | head -40
curl -s -o /dev/null -w '%{http_code}\n' "https://$STORE_HOST/actuator/health"
```

1. Sign in at `/admin/login`, reload the dashboard and verify the admin session persists. In the VM's `.env`, clear both bootstrap fields after saving the login in your password manager. Run `sudo docker compose up -d --wait backend` followed by `sudo docker compose restart frontend` from `/opt/glow` so Nginx resolves the recreated backend.
2. Upload a small PNG or JPEG in the admin product editor. Copy the returned `/images/upload-….png` URL and open it in a signed-out browser. Confirm the matching object exists in the private bucket.
3. Replace sample catalog and business details. Check prices, stock, shipping zones, taxes, contact information and policies. Register a test customer, request a reset and confirm the email link uses the public domain.
4. On a staging store, complete a COD order and a Razorpay test checkout. Verify the order, stock, confirmation email, capture and refund against the gateway dashboard. The repository's `deploy/smoke.py` places a real COD order in its target database.
5. During a planned maintenance window, reboot the VM and repeat the catalog, admin and uploaded-image checks. Record the release and backup location.

## 6. Back up, restore and update

From `/opt/glow` on the VM, create a PostgreSQL custom-format dump and restore it into a separate scratch database. The commands stop on error inside the subshell. Allow space for both the dump and the restored database.

```bash
(
  set -eu
  umask 077
  mkdir -p "$HOME/glow-backups"
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  dump="$HOME/glow-backups/glow-$stamp.dump"
  check="glow_check_$(date +%s)"
  sudo docker compose exec -T postgres sh -ec 'pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$dump.partial"
  mv "$dump.partial" "$dump"
  sudo docker compose exec -T postgres sh -ec 'createdb -U "$POSTGRES_USER" "$1"' sh "$check"
  sudo docker compose exec -T postgres sh -ec 'pg_restore --exit-on-error -U "$POSTGRES_USER" -d "$1"' sh "$check" < "$dump"
  sudo docker compose exec -T postgres sh -ec 'psql -U "$POSTGRES_USER" -d "$1" -c "select count(*) from orders"' sh "$check"
)
```

Compare the restored orders and Flyway history to the backup time, then remove only the scratch database after verifying its name. Schedule dumps at the interval your store can afford to lose and copy completed dumps to encrypted storage off the VM. Back up `.env` securely, keep copies of the release and proxy configuration, apply retention to bucket versions, and enable scheduled OCI boot/block volume backups for the disk holding Docker volumes. Include Redis and Caddy data in VM recovery drills. Monitor free disk, backup age, health, mail failures and payment exceptions. [Application monitoring queries](DEPLOYMENT.md#health-monitoring-and-recovery)

For an update, take a verified backup, record the old release, stage the new source, and copy the same inputs as step 2. When a release removes files, stage it in a clean directory to prevent obsolete migrations or source files entering the build. Carry over the production environment and host-specific proxy settings privately. Regenerate `nginx.oci.conf` from the new release as in step 4. From the deployment directory run:

```bash
sudo docker compose config --quiet
sudo docker compose build backend frontend
sudo docker compose up -d --wait backend frontend
sudo docker compose restart frontend
curl -fsS http://127.0.0.1:8080/actuator/health
```

Repeat the public checks. For a schema-compatible rollback, rebuild and start the recorded prior release using the same environment and named volumes. For an incompatible migration, pause incoming writes, restore the backup on a separate recovery VM, reconcile newer orders and gateway transactions, then switch traffic after validation. Preserve the original volumes throughout recovery. The `-v` flag on `docker compose down` deletes named volumes.

## Troubleshooting

| Symptom | First check |
| --- | --- |
| SSH times out | Verify public IP, route, SSH source CIDR and host firewall. For a key rejection, check the Ubuntu login name and corresponding private key. |
| Local catalog works, public HTTPS fails | Compare the public A/AAAA records with the VM addresses. Check both OCI and guest ingress, port ownership and `sudo docker compose logs --tail=100 edge`. |
| 502 or backend unhealthy | Run `sudo docker compose ps -a` and `sudo docker compose logs --tail=100 backend postgres redis frontend`. Check migrations, persistent database credentials and free RAM/disk. Restart the frontend after recreating the backend. |
| Upload returns 503, 403 or an unreadable URL | Check the bucket, customer key, home-region endpoint, IAM scope and exact `IMAGE_BASE_URL=/images`. Try a JPEG/PNG under 5 MB and 12 megapixels. |
| Reset email or payment callback fails | Verify SMTP STARTTLS and sender authorization, public `STORE_URL`, webhook delivery status and the signing secret for the active Razorpay mode. Inspect logs locally and redact credentials and customer data before sharing. |

After the first healthy deployment, enable [automatic deployments from GitHub main](ORACLE_CICD.md), then work through the [go-live checklist](GO_LIVE.md) before taking real orders.

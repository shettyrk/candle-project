# Go-live checklist: cash on delivery and Razorpay

This checklist takes the store from "deployed" to "taking real orders". It assumes a running Oracle deployment as in [ORACLE_DEPLOYMENT.md](ORACLE_DEPLOYMENT.md). Paths below use that guide's `/opt/glow` layout; adjust them if your server's deploy script keeps the release and `.env` elsewhere. Work through it in order. `deploy/preflight.py` checks most of it for you.

## 1. Accounts you need

| Service | Why | Notes |
| --- | --- | --- |
| Domain and DNS | Public HTTPS address | An A record pointing at the VM. Caddy obtains the certificate. |
| Razorpay | UPI, card and net-banking payments | Test keys work right away. **Live keys need account activation (KYC)**. Razorpay reviews the website and expects Terms, Privacy, Refund/Cancellation, Shipping and Contact pages. The store's editable policy pages cover these (Admin → Store → Content). |
| Transactional email (any SMTP provider) | Order confirmations, password resets, shipping updates | Verify your sending domain with SPF, DKIM and DMARC records, then use its SMTP credentials (usually port 587 with STARTTLS). |
| OCI Object Storage bucket | Product photos uploaded from the admin | Optional at launch, because the bundled photos work without it. See *Product uploads* in the Oracle guide. |

## 2. Production `.env` on the VM

Edit the production `.env`, `/opt/glow/.env` in the guide's layout (see step 3 of the Oracle guide for every variable). For launch these must be real:

- `STORE_URL=https://your-domain` with no trailing slash.
- `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH=true`, `SMTP_TLS=true`, and `MAIL_FROM` on your verified domain.
- `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` and `RAZORPAY_WEBHOOK_SECRET`. Start with **test** keys (`rzp_test_…`). The webhook secret is a separate value you choose when creating the webhook; it is not the key secret.

After changing `.env`, recreate the backend and then restart the frontend so Nginx resolves the new backend container. Run this in the directory your deployment runs Compose from (`/opt/glow/current` with the timer agent):

```bash
sudo docker compose -p glow-and-wick up -d --wait backend
sudo docker compose -p glow-and-wick restart frontend
```

## 3. Razorpay dashboard (test mode)

1. **Settings → Payment capture:** automatic capture.
2. **Settings → Webhooks → Add:** URL `https://your-domain/api/v1/payments/webhook`, secret = `RAZORPAY_WEBHOOK_SECRET`. Events: `payment.captured`, `payment.failed`, `order.paid`, `refund.processed`, `refund.failed`.

## 4. Store settings in the admin (`/admin`)

- **Store → Settings:** **Enable COD** and **Enable Razorpay checkout** ticked, delivery fees and free-shipping threshold, and your **GST rate** if you are registered (the sample store charges 0%). Under **Delivery zones**, enable the PIN-code prefixes you ship to, with delivery estimates.
- **Store → Content:** contact details and announcement, plus the Terms, Privacy, Refund, Shipping and Contact pages that Razorpay activation requires.
- **Catalog:** replace or archive the nine sample candles, then set real prices and stock. Disable the sample `GLOW10` coupon if you don't want it.
- Remove `ADMIN_EMAIL` and `ADMIN_PASSWORD` from `.env` once you can sign in (then apply as in step 2).

## 5. Run the preflight

On the VM, from the deployed release directory (it ships `deploy/preflight.py`):

```bash
python3 deploy/preflight.py --env /opt/glow/.env --origin https://your-domain --razorpay
```

It checks HTTPS and the redirect, secrets, email settings, the Razorpay keys (against Razorpay's API), that checkout offers COD and Razorpay, that the webhook is reachable, that sample products are gone, and that internal endpoints are hidden. Fix every `FAIL`; read every `WARN`. It places no orders. `--razorpay` sends the key pair only to `api.razorpay.com`.

## 6. Test every path in test mode

Use Razorpay's [test payment details](https://razorpay.com/docs/payments/payments/test-card-details/). Record the order IDs.

- [ ] **COD order:** order confirmed, stock reduced, confirmation email received.
- [ ] **Razorpay success:** order becomes PAID; in Razorpay → Webhooks, deliveries show **200**.
- [ ] **Razorpay failure:** order stays pending with "last payment attempt failed", and paying again succeeds.
- [ ] **Abandoned payment:** close the Razorpay window, wait for the reservation to expire, and the order is cancelled and its stock released.
- [ ] **Refund:** refund a paid order from the admin; it reaches REFUNDED after the `refund.processed` webhook.
- [ ] **Shipping:** add a carrier and tracking number, mark it delivered, and the customer sees tracking and can download the invoice.
- [ ] **Password reset email:** the link uses your domain.
- [ ] On a phone, complete a purchase on mobile data, not Wi-Fi.

## 7. Switch to live payments

Only after Razorpay has activated your account and every box above is ticked:

1. In Razorpay **live mode**, generate live keys and create a **separate live webhook** (same URL and events, new secret).
2. Put `rzp_live_…`, the live key secret and the live webhook secret in `.env`, and apply as in step 2.
3. Rerun the preflight with `--razorpay`. It should report `Razorpay LIVE keys configured` and no `FAIL`s.
4. Make one small real payment with your own card or UPI, confirm the order and webhook, then refund it from the admin.

## 8. After launch

- Back up PostgreSQL off the VM on a schedule (step 6 of the Oracle guide) and test a restore.
- Check daily: failed emails, pending refunds and webhook delivery failures in the Razorpay dashboard. The monitoring queries are in [DEPLOYMENT.md](DEPLOYMENT.md#health-monitoring-and-recovery).
- Reconcile Razorpay settlements against store orders weekly.

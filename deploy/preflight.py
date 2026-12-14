#!/usr/bin/env python3
"""Go-live preflight for a production Glow & Wick store.

Checks the production environment file and, with --origin, the public site.
It is read-only: it places no orders and changes no data. The only write is an
unsigned webhook request, which the backend rejects before touching anything.

    python3 deploy/preflight.py --env /opt/glow/.env --origin https://shop.example.com
    python3 deploy/preflight.py --env /opt/glow/.env --origin https://shop.example.com --razorpay

--razorpay also asks the Razorpay API whether the key pair in the env file is
accepted (a read-only request that sends the keys to api.razorpay.com only).

Exit status is 1 if any check FAILs, otherwise 0. WARN items need a decision.
"""
import argparse
import base64
import json
import ssl
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

SAMPLE_PRODUCTS = {"Amber Afterglow"}  # from the seeded demo catalog
results = []


def report(level, message):
    results.append(level)
    print(f"  [{level}] {message}")


def read_env(path):
    values = {}
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            value = value.strip()
            if len(value) >= 2 and value[0] == value[-1] and value[0] in "'\"":
                value = value[1:-1]
            values[key.strip()] = value
    return values


def check_env(env, origin):
    print("Environment file")
    get = lambda key: env.get(key, "")

    store_url = get("STORE_URL")
    if not store_url.startswith("https://"):
        report("FAIL", "STORE_URL must be the public https:// origin (secure cookies, reset links, CORS)")
    elif store_url.endswith("/"):
        report("FAIL", "STORE_URL must not end with a slash")
    elif origin and store_url != origin:
        report("FAIL", f"STORE_URL is {store_url} but the site checked is {origin}")
    else:
        report("OK", f"STORE_URL {store_url}")

    secrets = [get(k) for k in ("DB_PASSWORD", "REDIS_PASSWORD", "JWT_SECRET")]
    if any(len(s) < 32 for s in secrets):
        report("FAIL", "DB_PASSWORD, REDIS_PASSWORD and JWT_SECRET must each be at least 32 characters")
    elif len(set(secrets)) < 3:
        report("FAIL", "DB_PASSWORD, REDIS_PASSWORD and JWT_SECRET must be different from each other")
    else:
        report("OK", "database, Redis and JWT secrets are set and distinct")

    if get("ADMIN_PASSWORD"):
        report("WARN", "ADMIN_PASSWORD is still set: clear ADMIN_EMAIL/ADMIN_PASSWORD after the first admin sign-in")

    smtp = get("SMTP_HOST")
    if smtp in ("", "mail", "localhost", "127.0.0.1"):
        report("FAIL", f"SMTP_HOST is '{smtp or 'unset'}': customers will not receive order or password emails")
    elif get("SMTP_AUTH").lower() != "true" or get("SMTP_TLS").lower() != "true":
        report("WARN", "SMTP_AUTH and SMTP_TLS are usually both true for a real provider (port 587)")
    else:
        report("OK", f"SMTP via {smtp}:{get('SMTP_PORT') or '?'}")
    sender = get("MAIL_FROM")
    if not sender or sender.rsplit("@", 1)[-1].endswith((".test", ".example", "example.com")):
        report("FAIL", f"MAIL_FROM is '{sender or 'unset'}': use an address on your verified sending domain")

    key, secret, hook = get("RAZORPAY_KEY_ID"), get("RAZORPAY_KEY_SECRET"), get("RAZORPAY_WEBHOOK_SECRET")
    if not (key and secret and hook):
        report("FAIL", "RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET must all be set for online payments")
    elif hook == secret:
        report("FAIL", "RAZORPAY_WEBHOOK_SECRET must differ from RAZORPAY_KEY_SECRET")
    elif key.startswith("rzp_test_"):
        report("WARN", "Razorpay is in TEST mode: no real money moves. Switch to rzp_live_ keys after the test checklist")
    elif key.startswith("rzp_live_"):
        report("OK", "Razorpay LIVE keys configured")
    else:
        report("FAIL", "RAZORPAY_KEY_ID should start with rzp_test_ or rzp_live_")

    s3 = [get(k) for k in ("S3_ACCESS_KEY", "S3_SECRET_KEY", "S3_BUCKET")]
    if not any(s3):
        report("WARN", "S3 is not configured: admin image uploads will fail (bundled sample photos still work)")
    elif not all(s3) or not get("S3_ENDPOINT") or not get("IMAGE_BASE_URL"):
        report("FAIL", "S3_ENDPOINT, S3_ACCESS_KEY, S3_SECRET_KEY, S3_BUCKET and IMAGE_BASE_URL must be set together")
    else:
        report("OK", f"product uploads go to bucket {get('S3_BUCKET')}")

    if get("MARKETING_MAIL_ENABLED").lower() == "true":
        report("WARN", "marketing mail is enabled: confirm the opt-in flow was tested with the real sender")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def fetch(url, method="GET", body=None, headers=None, follow=True):
    """Return (status, headers, body bytes) without raising on HTTP errors."""
    opener = build_opener() if follow else build_opener(NoRedirect)
    request = Request(url, data=body, method=method, headers={"User-Agent": "glow-preflight", **(headers or {})})
    try:
        with opener.open(request, timeout=20) as response:
            return response.status, response.headers, response.read()
    except HTTPError as error:
        return error.code, error.headers, error.read()


def check_site(origin):
    print(f"Public site {origin}")
    host = urlsplit(origin).netloc
    try:
        status, headers, _ = fetch(f"http://{host}/", follow=False)
        location = headers.get("Location", "")
        if status in (301, 302, 307, 308) and location.startswith("https://"):
            report("OK", "HTTP redirects to HTTPS")
        else:
            report("FAIL", f"http://{host}/ returned {status} instead of a redirect to HTTPS")
    except (URLError, OSError) as error:
        report("WARN", f"could not reach port 80 ({error}); certificate renewal needs it open")

    try:
        status, headers, page = fetch(origin + "/")
    except ssl.SSLError as error:
        report("FAIL", f"TLS certificate problem: {error}")
        return
    except (URLError, OSError) as error:
        report("FAIL", f"storefront unreachable: {error}")
        return
    if status != 200:
        report("FAIL", f"storefront returned HTTP {status}")
        return
    if origin.startswith("https://"):
        report("OK", "storefront loads over a valid HTTPS certificate")
    else:
        report("FAIL", "storefront is served over plain HTTP: customers and Razorpay need HTTPS")
    if "checkout.razorpay.com" in headers.get("Content-Security-Policy", ""):
        report("OK", "Content-Security-Policy allows Razorpay checkout")
    else:
        report("FAIL", "Content-Security-Policy is missing or blocks checkout.razorpay.com")

    status, _, body = fetch(origin + "/api/v1/products?limit=100")
    try:
        catalog = json.loads(body) if status == 200 else None
        products = catalog.get("items", []) if catalog else None
    except ValueError:
        products = catalog = None
    if products is None:
        report("FAIL", f"catalog API returned HTTP {status}")
    elif not products:
        report("FAIL", "catalog API works but no products are published")
    else:
        report("OK", f"catalog API returns {catalog.get('total', len(products))} published products")
        samples = sorted(SAMPLE_PRODUCTS & {p.get("name") for p in products})
        if samples:
            report("WARN", f"sample products still published ({', '.join(samples)}): replace or archive the demo catalog")

    status, _, body = fetch(origin + "/api/v1/checkout/options")
    try:
        options = json.loads(body) if status == 200 else {}
    except ValueError:
        options = {}
    if not options:
        report("FAIL", f"checkout options returned HTTP {status}")
    else:
        report("OK" if options.get("codEnabled") else "FAIL",
               "cash on delivery is " + ("offered" if options.get("codEnabled") else "OFF: enable it in Admin → Store → Settings"))
        report("OK" if options.get("onlineEnabled") else "FAIL",
               "Razorpay is " + ("offered at checkout" if options.get("onlineEnabled") else
                                 "NOT offered: set the three RAZORPAY_* values and tick 'Enable Razorpay checkout' in Admin → Store → Settings"))
        if float(options.get("taxRate") or 0) == 0:
            report("WARN", "tax rate is 0: set your GST rate in Admin → Store → Settings if you are GST-registered")

    status, _, _ = fetch(origin + "/api/v1/payments/webhook", "POST", b"{}",
                         {"Content-Type": "application/json", "X-Razorpay-Signature": "0" * 64,
                          "X-Razorpay-Event-Id": "preflight"})
    if status == 400:
        report("OK", "payment webhook is reachable and rejects unsigned requests")
    elif status == 503:
        report("FAIL", "payment webhook says it is unconfigured: RAZORPAY_WEBHOOK_SECRET is not reaching the backend")
    else:
        report("FAIL", f"payment webhook returned HTTP {status} (expected 400 for an unsigned request)")

    exposed = [p for p in ("/actuator/health", "/swagger-ui/index.html", "/v3/api-docs")
               if fetch(origin + p)[0] == 200]
    if exposed:
        report("WARN", f"internal endpoints are public: {', '.join(exposed)} (the Oracle Caddyfile hides them)")
    else:
        report("OK", "health and API documentation endpoints are not public")


def check_razorpay(env):
    print("Razorpay API")
    key, secret = env.get("RAZORPAY_KEY_ID", ""), env.get("RAZORPAY_KEY_SECRET", "")
    if not (key and secret):
        report("FAIL", "no key pair to check")
        return
    token = base64.b64encode(f"{key}:{secret}".encode()).decode()
    try:
        status, _, _ = fetch("https://api.razorpay.com/v1/orders?count=1", headers={"Authorization": "Basic " + token})
    except (URLError, OSError) as error:
        report("FAIL", f"cannot reach api.razorpay.com: {error}")
        return
    if status == 200:
        report("OK", "Razorpay accepted the key pair")
    elif status == 401:
        report("FAIL", "Razorpay rejected the key ID/secret pair")
    else:
        report("FAIL", f"Razorpay API returned HTTP {status}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--env", help="production .env file, e.g. /opt/glow/.env")
    parser.add_argument("--origin", help="public HTTPS origin, e.g. https://shop.example.com")
    parser.add_argument("--razorpay", action="store_true", help="verify the Razorpay key pair with the Razorpay API")
    args = parser.parse_args()
    if not args.env and not args.origin:
        parser.error("give --env, --origin or both")
    origin = args.origin.rstrip("/") if args.origin else None

    env = {}
    if args.env:
        try:
            env = read_env(args.env)
        except OSError as error:
            parser.error(f"cannot read {args.env}: {error.strerror}")
        check_env(env, origin)
    if origin:
        check_site(origin)
    if args.razorpay:
        check_razorpay(env)

    fails, warns = results.count("FAIL"), results.count("WARN")
    print(f"\n{fails} failed, {warns} warnings, {results.count('OK')} passed")
    print("Not ready for customers: fix every FAIL." if fails else
          "Ready. Review the warnings above." if warns else "Ready.")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())

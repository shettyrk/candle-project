import { flushSync } from "react-dom";
import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ShoppingBag } from "lucide-react";
import { AddressFields, readAddress } from "./address";
import { downloadDocument, api, client, rupees, update, useApi, useStore, statusLabel, uuid } from "./api";
import { FreeShippingNudge, Summary, useRejectedCoupon } from "./shop";
import { Empty, Feedback, Heading, useAction } from "./ui";
import type { Address, Cart, Options, Order } from "./types";
export function Checkout() {
  const auth = useStore((s) => s.auth),
    opts = useApi<Options>("/checkout/options"),
    addresses = useApi<Address[]>("/account/addresses", !!auth),
    [selected, select] = useState(""),
    [giftWrap, setGiftWrap] = useState(false),
    [billing, setBilling] = useState(false),
    [method, setMethod] = useState("STANDARD"),
    [code, setCode] = useState(sessionStorage.getItem("coupon") || ""),
    [coupon, apply] = useState(code),
    // Once the order exists the cart is empty; re-quoting it with the used
    // coupon would fail with 422, so the quote stops refreshing.
    [orderPlaced, setOrderPlaced] = useState(false),
    q = useApi<Cart>(
      "/cart?deliveryMethod=" + method + "&giftWrap=" + giftWrap + "&couponCode=" + encodeURIComponent(coupon),
      !orderPlaced,
    ),
    a = useAction(),
    nav = useNavigate();
  useRejectedCoupon(coupon, q.error, () => {
    apply("");
    setCode("");
    sessionStorage.removeItem("coupon");
  });
  if (q.data && !q.data.items.length)
    return (
      <section className="section">
        <Heading>Checkout</Heading>
        <Empty title="Your bag is empty">
          <ShoppingBag />
          <p>Add a candle to your bag before checking out.</p>
          <p>
            <Link className="under" to="/shop">
              Shop candles
            </Link>
          </p>
        </Empty>
      </section>
    );
  return (
    <section className="section">
      <Heading>Checkout</Heading>
      {!auth && (
        <p>
          Continue as a guest or{" "}
          <Link className="under" to="/login?next=/checkout">
            sign in
          </Link>
          .
        </p>
      )}
      <div className="split">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(async () => {
              const body = {
                email: f.get("email"),
                shippingAddress: readAddress(f),
                ...(giftWrap ? { giftWrap: true } : {}),
                ...(f.get("giftMessage") ? { giftMessage: f.get("giftMessage") } : {}),
                billingAddress: billing ? readAddress(f, "bill-") : null,
                deliveryMethod: method,
                paymentMethod: f.get("payment"),
                couponCode: coupon,
              };
              const signature = JSON.stringify(body);
              let key = sessionStorage.getItem("checkout-key");
              if (!key || signature !== sessionStorage.getItem("checkout-input")) {
                key = uuid();
                sessionStorage.setItem("checkout-key", key);
                sessionStorage.setItem("checkout-input", signature);
              }
              const o = await api<Order>("/checkout", "POST", body, {
                "Idempotency-Key": key,
              });
              ["checkout-key", "checkout-input", "coupon"].forEach((k) => sessionStorage.removeItem(k));
              flushSync(() => setOrderPlaced(true));
              await client.invalidateQueries();
              nav("/orders/" + o.id);
            });
          }}
        >
          <h2>Shipping details</h2>
          <label>
            Email
            <input type="email" name="email" autoComplete="email" required defaultValue={auth?.email} />
          </label>
          {!!addresses.data?.length && (
            <label>
              Saved address
              <select value={selected} onChange={(e) => select(e.target.value)}>
                <option value="">New address</option>
                {addresses.data.map((ad) => (
                  <option value={ad.id} key={ad.id}>
                    {ad.line1}
                  </option>
                ))}
              </select>
            </label>
          )}
          <AddressFields key={selected} defaults={addresses.data?.find((ad) => String(ad.id) === selected)} />
          <label>
            <input type="checkbox" checked={billing} onChange={(e) => setBilling(e.target.checked)} /> Use a different
            billing address
          </label>
          {billing && <AddressFields prefix="bill-" />}
          <label>
            <input type="checkbox" checked={giftWrap} onChange={(e) => setGiftWrap(e.target.checked)} /> Gift wrapping{" "}
            {opts.data ? (Number(opts.data.giftWrapFee) > 0 ? rupees(opts.data.giftWrapFee) : "(free)") : ""}
          </label>
          <label>
            Gift message (optional)
            <textarea maxLength={300} name="giftMessage" />
          </label>
          <label>
            Delivery
            <select value={method} onChange={(e) => setMethod(e.target.value)}>
              <option value="STANDARD">Standard</option>
              <option value="EXPRESS">Express</option>
            </select>
          </label>
          <label>
            Payment
            <select aria-label="Payment" required name="payment">
              {opts.data?.onlineEnabled && <option value="RAZORPAY">UPI, card or net banking via Razorpay</option>}
              {opts.data?.codEnabled && <option value="COD">Cash on delivery</option>}
            </select>
          </label>
          <Feedback error={a.error} />
          <button
            className="wide-button"
            disabled={a.busy || !q.data?.items.length || !(opts.data?.onlineEnabled || opts.data?.codEnabled)}
          >
            {a.busy ? "Placing order…" : q.data?.total ? "Place order · " + rupees(q.data.total) : "Place order"}
          </button>
        </form>
        <aside className="checkout-summary">
          <h2>Your order</h2>
          <Feedback error={q.error || opts.error} />
          {q.data?.items.map((l) => (
            <p key={l.lineId}>
              {l.name} {l.inscription && "· " + l.inscription} × {l.quantity}
            </p>
          ))}
          <Summary q={q.data || {}} />
          <FreeShippingNudge
            q={q.data || {}}
            threshold={method === "STANDARD" ? opts.data?.freeShippingThreshold : 0}
          />
          <div className="inline coupon">
            <input
              aria-label="Coupon"
              placeholder="Coupon"
              autoCapitalize="characters"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <button
              onClick={() =>
                a.run(async () => {
                  await api("/checkout/validate-coupon", "POST", {
                    couponCode: code,
                    deliveryMethod: method,
                  });
                  apply(code);
                  sessionStorage.setItem("coupon", code);
                })
              }
            >
              Apply
            </button>
          </div>
        </aside>
      </div>
    </section>
  );
}
type GatewayResult = {
  razorpay_payment_id: string;
  razorpay_signature: string;
};
type Gateway = new (options: Record<string, unknown>) => { open: () => void };
async function pay(id: string) {
  const g = await api<{
    key: string;
    amount: number;
    currency: string;
    gatewayOrderId: string;
  }>("/payments/create-order", "POST", { orderId: id });
  if (!(window as Window & { Razorpay?: Gateway }).Razorpay)
    await new Promise<void>((resolve, reject) => {
      const s = document.createElement("script");
      s.src = "https://checkout.razorpay.com/v1/checkout.js";
      s.onload = () => resolve();
      s.onerror = () => reject(new Error("Could not load payment provider"));
      document.head.append(s);
    });
  const R = (window as Window & { Razorpay?: Gateway }).Razorpay!;
  await new Promise<void>((resolve, reject) =>
    new R({
      key: g.key,
      amount: g.amount,
      currency: g.currency,
      order_id: g.gatewayOrderId,
      name: "Glow & Wick",
      modal: { ondismiss: () => resolve() },
      handler: async (r: GatewayResult) => {
        try {
          await api("/payments/verify", "POST", { orderId: id, ...r });
          resolve();
        } catch (e) {
          reject(e);
        }
      },
    }).open(),
  );
  await client.invalidateQueries();
}
export function OrderView() {
  const { id } = useParams(),
    q = useApi<Order>("/orders/" + id),
    a = useAction();
  useEffect(() => {
    if (q.data?.status === "PAYMENT_PENDING") {
      const t = setInterval(() => q.refetch(), 10000);
      return () => clearInterval(t);
    }
  }, [q.data?.status]);
  return (
    <section className="section narrow">
      <Heading>Your order</Heading>
      <Feedback error={q.error || a.error} />
      {q.data && (
        <>
          <p>Order {id}</p>
          {q.data.status === "PAYMENT_PENDING" && q.data.paymentStatus === "ATTEMPT_FAILED" && (
            <p role="status">The last payment attempt failed. You can retry while the order is reserved.</p>
          )}
          {q.data.partialRefunds?.map((r) => (
            <p key={r.id}>
              Partial refund · {rupees(r.amount)} · {statusLabel(r.status)}
            </p>
          ))}
          {q.data.refundStatus && <p>Refund status · {statusLabel(q.data.refundStatus)}</p>}
          <h2>{statusLabel(q.data.status)}</h2>
          {q.data.items?.map((l, i) => (
            <p key={i}>
              {l.name} · {l.variantName} {l.inscription && "· " + l.inscription} × {l.quantity} · {rupees(l.price)}
            </p>
          ))}
          <p>Total {rupees(q.data.total)}</p>
          {q.data.giftWrap && <p>Gift wrapping · {rupees(q.data.giftWrapFee)}</p>}
          {q.data.giftMessage && <p>Gift message · {q.data.giftMessage}</p>}
          <button
            disabled={a.busy}
            onClick={() => a.run(() => downloadDocument("/orders/" + id + "/invoice", "invoice-" + id + ".txt"))}
          >
            Download invoice
          </button>
          {q.data.timeline && (
            <details>
              <summary>Order timeline</summary>
              {q.data.timeline.map((event, i) => (
                <p key={i}>
                  {new Date(event.created_at).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })} ·{" "}
                  {statusLabel(event.status)}
                </p>
              ))}
            </details>
          )}
          {q.data.trackingNumber && (
            <p>
              Manual shipping update · {q.data.carrier} · {q.data.trackingNumber}{" "}
              {q.data.trackingUrl && (
                <a href={q.data.trackingUrl} rel="noreferrer" target="_blank">
                  Courier tracking
                </a>
              )}
            </p>
          )}
          {q.data.status === "PAYMENT_PENDING" && (
            <button disabled={a.busy} onClick={() => a.run(() => pay(id!))}>
              Pay with Razorpay
            </button>
          )}
          {q.data.status === "DELIVERED" && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const reason = new FormData(e.currentTarget).get("reason");
                a.run(() => update("/orders/" + id + "/refund", "POST", { reason }), "Refund requested");
              }}
            >
              <label>
                Refund reason
                <input name="reason" required />
              </label>
              <button>Request refund</button>
            </form>
          )}
        </>
      )}
    </section>
  );
}

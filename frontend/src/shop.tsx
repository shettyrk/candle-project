import { flushSync } from "react-dom";
import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { Trash2, ShoppingBag } from "lucide-react";
import { downloadDocument, api, client, rupees, update, useApi, useStore, statusLabel, uuid } from "./api";
import { Card, Empty, Feedback, Heading, HeartButton, Quantity, Skeleton, useAction } from "./ui";
import type { Address, Cart, Category, Options, Order, Page, Product, Review, Totals } from "./types";
import { addressSchema } from "./validation";
export function Shop() {
  const { slug } = useParams();
  const [p, set] = useSearchParams(),
    cats = useApi<Category[]>("/categories"),
    list = useApi<Page<Product>>("/products?" + p.toString() + (slug ? "&collection=" + encodeURIComponent(slug) : ""));
  function field(key: string, v: string) {
    const next = new URLSearchParams(p);
    if (v) next.set(key, v);
    else next.delete(key);
    next.delete("page");
    set(next, { replace: true });
  }
  return (
    <section className="section">
      <Heading over="THE COLLECTION">Shop candles</Heading>
      <div className="filters">
        <input
          aria-label="Search candles"
          placeholder="Search candles"
          value={p.get("q") || ""}
          onChange={(e) => field("q", e.target.value)}
        />
        <select
          aria-label="Collection"
          value={p.get("category") || ""}
          onChange={(e) => field("category", e.target.value)}
        >
          <option value="">All collections</option>
          {cats.data?.map((c) => (
            <option key={c.id} value={c.slug}>
              {c.name}
            </option>
          ))}
        </select>
        <select aria-label="Sort products" value={p.get("sort") || ""} onChange={(e) => field("sort", e.target.value)}>
          {[
            ["", "Featured"],
            ["price-asc", "Price: low to high"],
            ["price-desc", "Price: high to low"],
            ["newest", "Newest"],
            ["best-selling", "Best selling"],
            ["popularity", "Popularity"],
          ].map(([v, t]) => (
            <option key={v} value={v}>
              {t}
            </option>
          ))}
        </select>
        <details>
          <summary>More filters</summary>
          <div className="fields">
            {[
              ["fragrance", "Fragrance"],
              ["waxType", "Wax type"],
              ["size", "Variant size"],
              ["minPrice", "Minimum price"],
              ["maxPrice", "Maximum price"],
              ["rating", "Minimum rating"],
            ].map(([k, t]) => (
              <label key={k}>
                {t}
                <input value={p.get(k) || ""} onChange={(e) => field(k, e.target.value)} />
              </label>
            ))}
            <label>
              <input
                type="checkbox"
                checked={p.get("available") === "true"}
                onChange={(e) => field("available", e.target.checked ? "true" : "")}
              />{" "}
              In stock
            </label>
          </div>
        </details>
      </div>
      <Feedback error={list.error} />
      {list.isLoading ? <Skeleton /> : <Grid items={list.data?.items || []} />}
      <div className="inline">
        {Number(p.get("page")) > 0 && (
          <button
            onClick={() => {
              p.set("page", String(Number(p.get("page")) - 1));
              set(p);
            }}
          >
            Previous
          </button>
        )}
        {(Number(p.get("page")) + 1) * 24 < (list.data?.total || 0) && (
          <button
            onClick={() => {
              p.set("page", String(Number(p.get("page")) + 1));
              set(p);
            }}
          >
            Next
          </button>
        )}
      </div>
    </section>
  );
}
function Grid({ items }: { items: Product[] }) {
  return items.length ? (
    <div className="product-grid">
      {items.map((p) => (
        <Card key={p.id} p={p} />
      ))}
    </div>
  ) : (
    <Empty title="No candles here yet">
      <Link className="under" to="/shop">
        Explore the collection
      </Link>
    </Empty>
  );
}
export function Wishlist() {
  const q = useApi<Page<Product>>("/wishlist");
  return (
    <section className="section">
      <Heading>Your wishlist</Heading>
      <Feedback error={q.error} />
      {q.isLoading ? <Skeleton /> : <Grid items={q.data?.items || []} />}
    </section>
  );
}
export function Detail() {
  const { slug } = useParams();
  const query = useApi<Product>("/products/" + slug);
  return (
    <section className="section">
      <Feedback error={query.error} />
      {query.data ? <ProductDetail key={slug} p={query.data} /> : query.isLoading ? <Skeleton /> : null}
    </section>
  );
}
function ProductDetail({ p }: { p: Product }) {
  const zoom = useRef<HTMLDialogElement>(null);
  const [idx, setIdx] = useState(0),
    [photo, setPhoto] = useState(0),
    [qty, setQty] = useState(1),
    [inscription, setInscription] = useState(""),
    [pin, setPin] = useState(""),
    [delivery, setDelivery] = useState("");
  const a = useAction(),
    nav = useNavigate(),
    v = p.variants[idx],
    reviews = useApi<Page<Review>>("/products/" + p.id + "/reviews"),
    auth = useStore((s) => s.auth),
    related = useApi<Page<Product>>("/products?limit=5&waxType=" + encodeURIComponent(p.waxType));
  useEffect(() => {
    document.title = (p.seoTitle || p.name) + " | Glow & Wick";
    document.querySelector("#product-schema")?.remove();
    const tag = document.createElement("script");
    tag.id = "product-schema";
    tag.type = "application/ld+json";
    tag.textContent = JSON.stringify({
      "@context": "https://schema.org",
      "@type": "Product",
      name: p.name,
      image: p.images,
      description: p.description,
      offers: {
        "@type": "Offer",
        price: p.price,
        priceCurrency: "INR",
        availability: "https://schema.org/" + (p.stock ? "InStock" : "OutOfStock"),
      },
    });
    document.head.append(tag);
    return () => tag.remove();
  }, [p]);
  const buy = (direct: boolean) =>
    a.run(
      async () => {
        await update("/cart/items", "POST", {
          variantId: v.id,
          quantity: qty,
          inscription,
        });
        if (direct) nav("/checkout");
      },
      direct ? "" : "Added to your bag",
    );
  return (
    <>
      <Link className="under" to="/shop">
        All candles
      </Link>
      <div className="detail">
        <div>
          <button
            type="button"
            className="photo-zoom"
            aria-label={"Enlarge photo of " + p.name}
            onClick={() => zoom.current?.showModal()}
          >
            <img className="detail-img" src={p.images[photo]} alt={p.altText?.[photo] || p.name} />
          </button>
          <dialog ref={zoom} className="photo-dialog" aria-label={"Enlarged photo of " + p.name}>
            <button autoFocus onClick={() => zoom.current?.close()}>
              Close photo
            </button>
            <img src={p.images[photo]} alt={p.altText?.[photo] || p.name} />
          </dialog>
          <div className="thumbs">
            {p.images.map((url, i) => (
              <button key={url + i} onClick={() => setPhoto(i)}>
                <img src={url} alt={"View " + (i + 1)} />
              </button>
            ))}
          </div>
        </div>
        <div>
          <p className="eyebrow">{p.category}</p>
          <h1>{p.name}</h1>
          <p>{p.fragrance}</p>
          <h3>
            {rupees(v.price)}{" "}
            {(v.originalPrice ?? p.comparePrice ?? 0) > v.price && (
              <del>{rupees(v.originalPrice ?? p.comparePrice ?? 0)}</del>
            )}
          </h3>
          <p>{p.description}</p>
          <label>
            Size
            <select
              value={idx}
              onChange={(e) => {
                setPhoto(Math.max(0, p.images.indexOf(p.variants[+e.target.value].image || "")));
                setIdx(+e.target.value);
                setQty(1);
              }}
            >
              {p.variants.map((v, i) => (
                <option key={v.id} value={i}>
                  {v.name}
                </option>
              ))}
            </select>
          </label>
          {p.customizable && (
            <label>
              Your candle label
              <input
                maxLength={60}
                required
                value={inscription}
                onChange={(e) => setInscription(e.target.value)}
                placeholder="Name or message, up to 60 characters"
              />
            </label>
          )}
          <p>{[v.size, v.weight].filter(Boolean).join(" · ")}</p>
          <p>{v.stock ? "In stock" : "Sold out"}</p>
          <div className="inline">
            <Quantity value={qty} max={v.stock} onChange={setQty} />
            <HeartButton id={p.id} />
          </div>
          <div className="inline buy-actions">
            <button disabled={!v.stock || a.busy || (p.customizable && !inscription.trim())} onClick={() => buy(false)}>
              Add to bag
            </button>
            <button
              className="secondary"
              disabled={!v.stock || a.busy || (p.customizable && !inscription.trim())}
              onClick={() => buy(true)}
            >
              Buy now
            </button>
          </div>
          <dl>
            {[
              ["Fragrance notes", p.fragrance],
              ["Wax", p.waxType],
              ["Burn time", p.burnTime],
              ["Weight", p.weight],
              ["Dimensions", p.dimensions],
              ...Object.entries(p.specifications || {}),
            ].map(([k, val]) => (
              <div key={k}>
                <dt>{k}</dt>
                <dd>{val}</dd>
              </div>
            ))}
          </dl>
          <form
            className="inline"
            onSubmit={(e) => {
              e.preventDefault();
              a.run(async () =>
                setDelivery((await api<{ message: string }>("/shipping/check?pin=" + encodeURIComponent(pin))).message),
              );
            }}
          >
            <input
              aria-label="Delivery PIN code"
              placeholder="Delivery PIN"
              pattern="[1-9][0-9]{5}"
              inputMode="numeric"
              autoComplete="postal-code"
              maxLength={6}
              value={pin}
              onChange={(e) => setPin(e.target.value)}
              required
            />
            <button>Check</button>
          </form>
          <p>{delivery}</p>
          <Link to="/candle-care" className="under">
            Care and safety instructions
          </Link>
        </div>
      </div>
      <h2>Customer reviews</h2>
      <Feedback error={reviews.error} />
      {reviews.data?.items.map((r) => (
        <blockquote key={r.id}>
          <strong>{r.title}</strong> {r.rating}/5 · {r.name}
          {r.verifiedPurchase && " · Verified purchase"}
          <p>{r.comment}</p>
          {auth && !r.own && (
            <details>
              <summary>Report review</summary>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  const form = e.currentTarget,
                    reason = new FormData(form).get("reason");
                  a.run(async () => {
                    await update("/reviews/" + r.id + "/reports", "POST", { reason });
                    form.reset();
                  }, "Report submitted for moderation");
                }}
              >
                <label>
                  Reason
                  <textarea required name="reason" maxLength={1000} />
                </label>
                <button disabled={a.busy}>Submit report</button>
              </form>
            </details>
          )}
        </blockquote>
      ))}
      {reviews.data?.total === 0 && <p>No reviews yet.</p>}
      {auth && (
        <form
          className="fields"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(
              () =>
                update("/products/" + p.id + "/reviews", "POST", {
                  title: f.get("title"),
                  rating: Number(f.get("rating")),
                  comment: f.get("comment"),
                }),
              "Review saved",
            );
          }}
        >
          <label>
            Rating
            <select name="rating">
              {[5, 4, 3, 2, 1].map((n) => (
                <option key={n}>{n}</option>
              ))}
            </select>
          </label>
          <label>
            Review title
            <input name="title" maxLength={150} />
          </label>
          <label>
            Your review
            <textarea required name="comment" />
          </label>
          <button>Submit review</button>
        </form>
      )}
      <h2>More from the collection</h2>
      <Grid items={(related.data?.items || []).filter((i) => i.id !== p.id).slice(0, 4)} />
    </>
  );
}
export function Summary({ q }: { q: Partial<Totals> }) {
  return (
    <dl className="summary">
      {!!q.giftWrapFee && (
        <div>
          <dt>Gift wrapping</dt>
          <dd>{rupees(q.giftWrapFee)}</dd>
        </div>
      )}
      {(["subtotal", "discount", "shipping", "tax", "total"] as const)
        .filter((k) => !((k === "discount" || k === "tax") && !Number(q[k])))
        .map((k) => (
          <div key={k}>
            <dt>{k}</dt>
            <dd>
              {k === "discount" ? "−" : ""}
              {k === "shipping" && q.shipping !== undefined && !Number(q.shipping) && !!q.subtotal
                ? "Free"
                : rupees(q[k])}
            </dd>
          </div>
        ))}
    </dl>
  );
}
/** Progress towards free standard delivery, using the same rule as the server (subtotal minus discount). */
export function FreeShippingNudge({ q, threshold }: { q: Partial<Totals>; threshold?: number }) {
  const limit = Number(threshold),
    net = Number(q.subtotal || 0) - Number(q.discount || 0);
  if (!limit || !q.subtotal) return null;
  const remaining = limit - net;
  return (
    <div className="free-shipping" role="status">
      <p>
        {remaining > 0 ? (
          <>
            Add <b>{rupees(remaining)}</b> more for free standard delivery
          </>
        ) : (
          "Your order qualifies for free standard delivery"
        )}
      </p>
      <div className="free-shipping-bar" aria-hidden="true">
        <span style={{ width: Math.min(100, (net / limit) * 100) + "%" }} />
      </div>
    </div>
  );
}
export function Bag() {
  const [code, setCode] = useState(sessionStorage.getItem("coupon") || ""),
    [applied, setApplied] = useState(code),
    q = useApi<Cart>("/cart?couponCode=" + encodeURIComponent(applied)),
    opts = useApi<Options>("/checkout/options"),
    a = useAction();
  const removeCoupon = () => {
    setApplied("");
    setCode("");
    sessionStorage.removeItem("coupon");
  };
  return (
    <section className="section">
      <Heading>Your shopping bag</Heading>
      <Feedback error={q.error || a.error} />
      {q.isLoading ? (
        <Skeleton />
      ) : q.data?.items.length ? (
        <div className="split">
          <div>
            {q.data.items.map((l) => (
              <div className="bag-row" key={l.lineId}>
                <img src={l.image} alt={l.name} />
                <div>
                  <Link to={"/products/" + l.slug}>
                    <h3>{l.name}</h3>
                  </Link>
                  <p>
                    {l.variantName} {l.inscription && "· " + l.inscription} · {rupees(l.price)}
                  </p>
                  <Quantity
                    value={l.quantity}
                    max={l.stock}
                    disabled={a.busy}
                    onChange={(quantity) =>
                      a.run(() =>
                        update("/cart/lines/" + l.lineId, "PUT", {
                          quantity,
                        }),
                      )
                    }
                  />
                </div>
                <button
                  className="icon"
                  aria-label={"Remove " + l.name}
                  onClick={() => a.run(() => update("/cart/lines/" + l.lineId, "DELETE"))}
                >
                  <Trash2 />
                </button>
              </div>
            ))}
          </div>
          <aside>
            <h2>Order summary</h2>
            <FreeShippingNudge q={q.data} threshold={opts.data?.freeShippingThreshold} />
            <form
              className="inline coupon"
              onSubmit={(e) => {
                e.preventDefault();
                a.run(
                  async () => {
                    await api("/checkout/validate-coupon", "POST", {
                      couponCode: code,
                    });
                    setApplied(code);
                    sessionStorage.setItem("coupon", code);
                  },
                  code ? "Coupon applied" : "Coupon removed",
                );
              }}
            >
              <input
                aria-label="Coupon code"
                placeholder="Coupon code"
                autoCapitalize="characters"
                value={code}
                onChange={(e) => setCode(e.target.value)}
              />
              <button>Apply</button>
            </form>
            {applied && (
              <p className="applied-coupon">
                Coupon <b>{applied}</b> applied.{" "}
                <button type="button" className="textbtn" onClick={removeCoupon}>
                  Remove
                </button>
              </p>
            )}
            <Summary q={q.data} />
            <Link className="button wide-button" to="/checkout">
              Continue to checkout
            </Link>
          </aside>
        </div>
      ) : (
        !q.error && (
          <Empty title="Your bag is empty">
            <ShoppingBag />
            <p>
              <Link className="under" to="/shop">
                Shop candles
              </Link>
            </p>
          </Empty>
        )
      )}
    </section>
  );
}
type AddressInput = {
  label: string;
  autoComplete: string;
  type?: string;
  inputMode?: "tel" | "numeric";
  maxLength?: number;
  wide?: boolean;
};
/** Label, browser autofill token and phone-keyboard hint for each address field. */
const addressInputs: Record<
  keyof Address & ("name" | "phone" | "line1" | "line2" | "city" | "state" | "pin"),
  AddressInput
> = {
  name: { label: "Full name", autoComplete: "name" },
  phone: { label: "Phone", autoComplete: "tel", type: "tel", inputMode: "tel" },
  line1: { label: "Address line 1", autoComplete: "address-line1", wide: true },
  line2: { label: "Address line 2", autoComplete: "address-line2", wide: true },
  city: { label: "City", autoComplete: "address-level2" },
  state: { label: "State", autoComplete: "address-level1" },
  pin: { label: "PIN code", autoComplete: "postal-code", inputMode: "numeric", maxLength: 6 },
};
export function AddressFields({ prefix = "", defaults }: { prefix?: string; defaults?: Address }) {
  const section = prefix ? "billing " : "shipping ";
  return (
    <div className="fields address-fields">
      {(Object.keys(addressInputs) as (keyof typeof addressInputs)[]).map((k) => {
        const field = addressInputs[k];
        return (
          <label key={k} className={field.wide ? "wide" : undefined}>
            {field.label}
            <input
              required={k !== "line2"}
              name={prefix + k}
              defaultValue={defaults?.[k]}
              maxLength={field.maxLength ?? 200}
              type={field.type}
              inputMode={field.inputMode}
              autoComplete={section + field.autoComplete}
            />
          </label>
        );
      })}
    </div>
  );
}
export function readAddress(f: FormData, prefix = "") {
  return addressSchema.parse(
    Object.fromEntries(
      ["name", "phone", "line1", "line2", "city", "state", "pin"].map((k) => [k, String(f.get(prefix + k) || "")]),
    ),
  );
}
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

import { SubscriptionLink } from "./marketing";
import React, { useEffect, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import {
  BrowserRouter,
  Link,
  Route,
  Outlet,
  Navigate,
  Routes,
  useLocation,
  useNavigate,
  useNavigationType,
} from "react-router-dom";
import { QueryClientProvider } from "@tanstack/react-query";
import { Flame, Search, Heart, UserRound, ShoppingBag, Menu, X, Truck, Leaf, Gift, Sparkles } from "lucide-react";
import { api, client, useApi, useStore } from "./api";
import { Card, ErrorBoundary, Feedback, Skeleton, useAction } from "./ui";
import type { Cart, Page, Product, Category, Options } from "./types";
import { Shop, Detail, Wishlist, Bag } from "./shop";
import { AdminLayout } from "./layouts/AdminLayout";
import { SessionBoundary, GuestRoute, CustomerRoute, AdminRoute, StatusPage } from "./routes/guards";
import "./admin.css";
import "./style.css";
// Loaded on demand: most visits only browse, so the first download leaves these out.
const Admin = React.lazy(() => import("./admin").then((m) => ({ default: m.Admin })));
const Checkout = React.lazy(() => import("./checkout").then((m) => ({ default: m.Checkout })));
const OrderView = React.lazy(() => import("./checkout").then((m) => ({ default: m.OrderView })));
const Account = React.lazy(() => import("./pages").then((m) => ({ default: m.Account })));
const Access = React.lazy(() => import("./pages").then((m) => ({ default: m.Access })));
const Info = React.lazy(() => import("./pages").then((m) => ({ default: m.Info })));

function CollectionList() {
  const rows = useApi<(Category & { description: string; banner?: string })[]>("/collections");
  return (
    <section className="section">
      <h1>Collections</h1>
      <Feedback error={rows.error} />
      <div className="product-grid">
        {rows.data?.map((r) => (
          <article key={r.id}>
            {r.banner && (
              <img src={r.banner} loading="lazy" alt={r.name} style={{ width: "100%", objectFit: "cover" }} />
            )}
            <h2>
              <Link to={"/collections/" + r.slug}>{r.name}</Link>
            </h2>
            <p>{r.description}</p>
          </article>
        ))}
      </div>
    </section>
  );
}
function Tracking() {
  const nav = useNavigate();
  return (
    <section className="section narrow">
      <h1>Track your order</h1>
      <p>
        Enter the order number from your confirmation. Use the browser used for guest checkout or sign in to your
        customer account.
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          nav("/orders/" + encodeURIComponent(String(new FormData(e.currentTarget).get("order")).trim()));
        }}
      >
        <label>
          Order number
          <input name="order" required />
        </label>
        <button>View order</button>
      </form>
    </section>
  );
}
function Brand() {
  const config = useApi<{ storeName: string; logoUrl?: string }>("/studio");
  return (
    <Link to="/" className="brand">
      {config.data?.logoUrl ? (
        <img alt="" width={32} height={32} src={config.data.logoUrl} />
      ) : (
        <Flame strokeWidth={1.3} />
      )}
      <span>
        {config.data?.storeName && config.data.storeName !== "Glow & Wick" ? (
          config.data.storeName
        ) : (
          <>
            Glow <i>&</i> Wick
          </>
        )}
      </span>
    </Link>
  );
}
export function CustomerLayout() {
  const [menu, setMenu] = useState(false),
    [search, setSearch] = useState(false),
    nav = useNavigate(),
    loc = useLocation(),
    navigation = useNavigationType(),
    lastPath = useRef(""),
    studio = useApi<{ announcement: string }>("/studio"),
    bag = useApi<Cart>("/cart"),
    notice = useStore((s) => s.message),
    notify = useStore((s) => s.notify),
    options = useApi<Options>("/checkout/options");
  useEffect(() => {
    setMenu(false);
    setSearch(false);
    // Filtering a list rewrites the query string in place; keep the reader where they are.
    if (loc.pathname !== lastPath.current || navigation !== "REPLACE") window.scrollTo(0, 0);
    lastPath.current = loc.pathname;
    if (!loc.pathname.startsWith("/products/")) document.title = "Glow & Wick | Handcrafted Candles";
  }, [loc.pathname, loc.search]);
  useEffect(() => {
    if (notice) {
      const id = setTimeout(() => notify(""), 3500);
      return () => clearTimeout(id);
    }
  }, [notice, notify]);
  return (
    <>
      <a href="#content" className="skip">
        Skip to content
      </a>
      <div className="offer">
        <Sparkles size={13} />{" "}
        {studio.data?.announcement ||
          (options.data
            ? "Complimentary shipping on orders over ₹" + options.data.freeShippingThreshold.toLocaleString("en-IN")
            : "Small-batch candles, hand-poured in India")}{" "}
        <Sparkles size={13} />
      </div>
      <header className="nav">
        <button className="mobile icon" aria-label="Toggle menu" onClick={() => setMenu(!menu)}>
          {menu ? <X /> : <Menu />}
        </button>
        <Brand />
        <nav className={menu ? "open" : ""}>
          <Link to="/shop">Shop candles</Link>
          <Link to="/collections">Collections</Link>
          <Link to="/shop?category=gifts">Gifting</Link>
          <Link to="/about">Our story</Link>
        </nav>
        <div className="tools">
          <button className="icon" aria-label="Search candles" onClick={() => setSearch(!search)}>
            <Search />
          </button>
          <Link aria-label="Account" to="/account">
            <UserRound />
          </Link>
          <Link aria-label="Wishlist" to="/wishlist">
            <Heart />
          </Link>
          <Link className="bag-icon" aria-label="Shopping bag" to="/cart">
            <ShoppingBag />
            <b>{bag.data?.items.reduce((n, l) => n + l.quantity, 0) || 0}</b>
          </Link>
        </div>
      </header>
      {search && (
        <form
          className="searchbar"
          onSubmit={(e) => {
            e.preventDefault();
            nav("/shop?q=" + encodeURIComponent(String(new FormData(e.currentTarget).get("q"))));
            setSearch(false);
          }}
        >
          <input
            autoFocus
            name="q"
            aria-label="Search fragrance or candle"
            placeholder="Search by candle or fragrance"
          />
          <button>Search</button>
        </form>
      )}
      <main id="content">
        <ErrorBoundary page={loc.pathname}>
          <React.Suspense
            fallback={
              <section className="section" role="status">
                Loading page…
              </section>
            }
          >
            <Outlet />
          </React.Suspense>
        </ErrorBoundary>
      </main>
      <Footer />
      {notice && (
        <div role="status" className="toast">
          {notice}
        </div>
      )}
    </>
  );
}
export function Products({ path }: { path: string }) {
  const q = useApi<Page<Product>>(path);
  return (
    <>
      {q.isLoading ? <Skeleton /> : <Feedback error={q.error} />}
      <div className="product-grid">
        {q.data?.items.map((p) => (
          <Card key={p.id} p={p} />
        ))}
      </div>
    </>
  );
}
function Home() {
  const studio = useApi<Record<string, string>>("/studio"),
    testimonials = useApi<{ name: string; comment: string; product: string }[]>("/testimonials"),
    categories = useApi<Category[]>("/categories"),
    { hash } = useLocation();
  useEffect(() => {
    if (hash === "#collections") document.getElementById("collections")?.scrollIntoView();
  }, [hash]);
  const images: Record<string, string> = {
    signature: "amber",
    botanical: "rose",
    sculptural: "sculpture",
    gifts: "gift",
    festival: "fig",
    celebrations: "lavender",
  };
  return (
    <>
      <section
        className="hero"
        style={
          studio.data?.heroImage
            ? {
                backgroundImage:
                  "linear-gradient(90deg,#27150966,transparent 75%),url(" + JSON.stringify(studio.data.heroImage) + ")",
              }
            : undefined
        }
      >
        <div className="hero-copy">
          <p className="eyebrow">
            <span /> THE SIGNATURE COLLECTION
          </p>
          <h1>
            {studio.data?.heroHeading || "A little light."}
            <br />
            <em>{studio.data?.heroSubheading || "A slower life."}</em>
          </h1>
          <p>
            Hand-poured candles for quiet evenings,
            <br />
            thoughtful gifts, and everyday rituals.
          </p>
          <Link className="button ivory" to="/shop">
            Explore the collection
          </Link>
        </div>
        <span className="hero-note">HAND-POURED IN INDIA</span>
      </section>
      <div className="benefits">
        <span>
          <Leaf /> Plant-based wax
        </span>
        <span>
          <Flame /> Hand-poured in small batches
        </span>
        <span>
          <Gift /> Thoughtful gifting
        </span>
        <span>
          <Truck /> India-wide delivery
        </span>
      </div>
      <section className="section">
        <div className="section-head">
          <div>
            <p className="eyebrow">THE CANDLE SHELF</p>
            <h2>Shop our bestsellers</h2>
          </div>
          <Link className="under" to="/shop?sort=best-selling">
            Shop all candles
          </Link>
        </div>
        <Products path="/products?sort=best-selling&limit=4" />
      </section>
      <section className="section tint" id="collections">
        <div className="section-head">
          <div>
            <p className="eyebrow">FIND YOUR RITUAL</p>
            <h2>Shop by collection</h2>
          </div>
        </div>
        <Feedback error={categories.error} />
        <div className="collections">
          {categories.data?.map((c) => (
            <Link to={"/shop?category=" + c.slug} key={c.id}>
              <img loading="lazy" src={"/images/" + (images[c.slug] || "amber") + ".webp"} alt="" />
              <h3>{c.name}</h3>
            </Link>
          ))}
        </div>
      </section>
      <section className="section">
        <div className="section-head">
          <h2>New to the studio</h2>
          <Link className="under" to="/shop?sort=newest">
            All new arrivals
          </Link>
        </div>
        <Products path="/products?sort=newest&limit=4" />
      </section>
      <section className="editorial">
        <img loading="lazy" src="/images/gift.webp" alt="Ribbon-wrapped candle gift collection" />
        <div>
          <p className="eyebrow">THE GIFT EDIT</p>
          <h2>Give a little glow.</h2>
          <p>Discover scented sets for celebrations, weddings and the people who make a house feel like home.</p>
          <Link className="button" to="/shop?category=gifts">
            Shop gift sets
          </Link>{" "}
          <Link className="under" to="/contact">
            Corporate gifting
          </Link>
        </div>
      </section>
      {Boolean(testimonials.data?.length) && (
        <section className="section">
          <h2>Letters from candle lovers</h2>
          {testimonials.data?.map((r, i) => (
            <blockquote key={i}>
              “{r.comment}”{" "}
              <cite>
                {r.name} · {r.product}
              </cite>
            </blockquote>
          ))}
        </section>
      )}
      <section className="section">
        <div className="section-head">
          <h2>From our studio</h2>
          <Link className="under" to="/about">
            Our story
          </Link>
        </div>
        <div className="gallery">
          {["studio", "lavender", "sculpture", "fig"].map((n) => (
            <img key={n} loading="lazy" alt={"Candle studio · " + n} src={"/images/" + n + ".webp"} />
          ))}
        </div>
      </section>
    </>
  );
}
function Footer() {
  const a = useAction(),
    studio = useApi<Record<string, string>>("/studio");
  return (
    <footer>
      <div className="footer-main">
        <div>
          <Brand />
          <p>{studio.data?.footerCopy}</p>
          {studio.data?.instagramUrl && <a href={studio.data.instagramUrl}>Instagram</a>}
        </div>
        <div>
          <strong>Explore</strong>
          {[
            ["Shop candles", "shop"],
            ["Fragrance guide", "fragrance-guide"],
            ["Candle care", "candle-care"],
            ["Our story", "about"],
          ].map(([s, l]) => (
            <Link key={l} to={"/" + l}>
              {s}
            </Link>
          ))}
        </div>
        <div>
          <strong>Customer care</strong>
          {[
            ["Contact", "contact"],
            ["FAQ", "faq"],
            ["Shipping", "shipping"],
            ["Returns", "returns"],
          ].map(([s, l]) => (
            <Link key={l} to={"/" + l}>
              {s}
            </Link>
          ))}
        </div>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const form = e.currentTarget;
            const email = new FormData(form).get("email");
            a.run(async () => {
              await api("/newsletter", "POST", { email });
              form.reset();
            }, "Subscription request recorded");
          }}
        >
          <h3>Letters from the studio</h3>
          <p>Seasonal scents and first access to new collections.</p>
          <div className="inline">
            <input type="email" name="email" required aria-label="Newsletter email" placeholder="Email address" />
            <button disabled={a.busy}>Subscribe</button>
          </div>
        </form>
      </div>
      <div className="legal">
        <span>© Glow & Wick</span>
        <Link to="/privacy">Privacy</Link>
        <Link to="/terms">Terms</Link>
        <span>India · INR ₹</span>
      </div>
    </footer>
  );
}
createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <ErrorBoundary>
      <QueryClientProvider client={client}>
        <BrowserRouter>
          <SessionBoundary>
            <React.Suspense fallback={<p role="status">Loading workspace…</p>}>
              <Routes>
                <Route element={<GuestRoute admin />}>
                  <Route path="/admin/login" element={<Access mode="login" admin />} />
                </Route>
                <Route element={<AdminRoute />}>
                  <Route path="/admin" element={<AdminLayout />}>
                    <Route index element={<Navigate replace to="dashboard" />} />
                    <Route path="*" element={<Admin />} />
                  </Route>
                </Route>
                <Route element={<CustomerLayout />}>
                  <Route index element={<Home />} />
                  <Route path="shop" element={<Shop />} />
                  <Route path="search" element={<Shop />} />
                  <Route path="collections" element={<CollectionList />} />
                  <Route path="collections/:slug" element={<Shop />} />
                  <Route path="track-order" element={<Tracking />} />
                  <Route path="products/:slug" element={<Detail />} />
                  <Route path="cart" element={<Bag />} />
                  <Route path="wishlist" element={<Wishlist />} />
                  <Route path="checkout" element={<Checkout />} />
                  <Route path="orders/:id" element={<OrderView />} />
                  <Route path="order-confirmation/:id" element={<OrderView />} />
                  <Route element={<CustomerRoute />}>
                    <Route path="account" element={<Account />} />
                    <Route path="account/orders/:id" element={<OrderView />} />
                    {["preferences", "profile", "addresses", "orders", "security", "reviews", "returns"].map((p) => (
                      <Route key={p} path={"account/" + p} element={<Account key={p} />} />
                    ))}
                  </Route>
                  <Route element={<GuestRoute />}>
                    {["login", "register"].map((p) => (
                      <Route key={p} path={p} element={<Access mode={p} />} />
                    ))}
                  </Route>
                  {["forgot-password", "reset-password"].map((p) => (
                    <Route key={p} path={p} element={<Access mode={p} />} />
                  ))}
                  <Route path="forbidden" element={<StatusPage status={403} />} />
                  <Route path="unauthorized" element={<StatusPage status={401} />} />
                  <Route path="newsletter/:action" element={<SubscriptionLink />} />
                  <Route path=":page" element={<Info />} />
                  <Route path="*" element={<StatusPage status={404} />} />
                </Route>
              </Routes>
            </React.Suspense>
          </SessionBoundary>
        </BrowserRouter>
      </QueryClientProvider>
    </ErrorBoundary>
  </React.StrictMode>,
);

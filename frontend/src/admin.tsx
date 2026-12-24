import { Campaigns } from "./marketing";
import { useState } from "react";
import { Link, Routes, Route, useLocation, useNavigate, useParams } from "react-router-dom";
import { client, downloadDocument, api, rupees, update, useApi, useStore, statusLabel, shortId, uuid } from "./api";
import { Feedback, Heading, useAction, useDebounced } from "./ui";
import { StatusPage } from "./routes/guards";
import type { Category, Id, Order, Page, Product, Options, Variant } from "./types";
type Row = Record<string, string | number | boolean | null>;
const labels: Record<string, string> = {
  slug: "URL slug",
  fragrance: "Fragrance notes",
  comparePrice: "Compare-at price (₹)",
  seoTitle: "SEO title",
  seoDescription: "SEO description",
  price: "Price (₹)",
  standardFee: "Standard delivery fee (₹)",
  expressFee: "Express delivery fee (₹)",
  giftWrapFee: "Gift wrap fee (₹)",
  freeShippingThreshold: "Free shipping on orders above (₹)",
  taxRate: "Tax rate (%)",
  code: "Coupon code",
  value: "Discount value",
  minOrder: "Minimum order (₹)",
  min_order: "Minimum order (₹)",
  maxDiscount: "Maximum discount (₹)",
  max_discount: "Maximum discount (₹)",
  usageLimit: "Total uses allowed",
  perCustomerLimit: "Uses per customer",
  startsAt: "Starts",
  expiresAt: "Expires",
  first_order: "First order only",
  id: "ID",
};
/** Human label for an API field name such as waxType or min_order. */
function label(key: string) {
  if (labels[key]) return labels[key];
  const words = key
    .replace(/_/g, " ")
    .replace(/([a-z])([A-Z])/g, "$1 $2")
    .toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}
/** Readable table value: Yes/No, local date-time, and a dash for empty. */
function cell(value: Row[string] | undefined, key = "") {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "string" && /status|type|kind|method/i.test(key) && /^[A-Z]+(_[A-Z]+)*$/.test(value))
    return statusLabel(value);
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(value)) {
    const date = new Date(value);
    if (!Number.isNaN(date.getTime())) return date.toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" });
  }
  return String(value);
}
export function Admin() {
  const records: Record<string, string> = {
    inventory: "inventory",
    "inventory/adjustments": "inventory/history",
    payments: "payments",
    refunds: "refunds",
    shipments: "shipments",

    newsletter: "subscribers",
    media: "media",
    notifications: "notifications",
    "audit-logs": "audit-logs",
    reviews: "reviews",
  };
  const current = useLocation().pathname.split("/")[2],
    exportAction = useAction();
  const screen = (label: string, element: React.ReactNode) => (
    <section className="admin-page">
      <h1>{label}</h1>
      {["products", "orders", "inventory"].includes(current) && (
        <button
          className="secondary"
          disabled={exportAction.busy}
          onClick={() => exportAction.run(() => downloadDocument("/admin/exports/" + current, current + ".csv"))}
        >
          Export {current} CSV
        </button>
      )}
      <Feedback error={exportAction.error} />
      {element}
    </section>
  );
  return (
    <Routes>
      {["dashboard", "analytics", "reports"].map((path) => (
        <Route key={path} path={path} element={screen(path === "dashboard" ? "Store overview" : path, <Dashboard />)} />
      ))}
      <Route path="products" element={screen("Products", <Products />)} />
      <Route path="categories" element={screen("Categories", <Products categoriesOnly />)} />
      {["products/new", "products/:id", "products/:id/edit"].map((path) => (
        <Route key={path} path={path} element={screen("Product details", <ProductRoute />)} />
      ))}
      {["orders", "orders/:id"].map((path) => (
        <Route key={path} path={path} element={screen("Orders", <Orders />)} />
      ))}
      {["customers", "customers/:id"].map((path) => (
        <Route key={path} path={path} element={screen("Customers", <Customers />)} />
      ))}
      <Route path="content" element={screen("Storefront content", <Editorial />)} />
      <Route path="collections" element={screen("Collections", <CollectionsEditor />)} />
      <Route
        path="marketing"
        element={screen(
          "Marketing",
          <>
            <Campaigns />
            <h2>Customer inquiries</h2>
            <Records path="/admin/messages" />
          </>,
        )}
      />
      <Route path="coupons" element={screen("Coupons", <Coupons />)} />
      {["settings", "settings/shipping", "settings/taxes", "settings/payments"].map((path) => (
        <Route key={path} path={path} element={screen("Checkout settings", <Settings />)} />
      ))}
      {["settings/general", "settings/email"].map((path) => (
        <Route key={path} path={path} element={screen("Studio settings", <StudioSettings />)} />
      ))}
      <Route path="team" element={screen("Administrators", <Team />)} />
      {["profile", "settings/security"].map((path) => (
        <Route key={path} path={path} element={screen("Administrator account", <SecurityPanel />)} />
      ))}
      {Object.entries(records).map(([path, endpoint]) => (
        <Route
          key={path}
          path={path}
          element={screen(path.replaceAll("-", " "), <Records key={endpoint} path={"/admin/" + endpoint} />)}
        />
      ))}
      <Route path="*" element={<StatusPage status={404} />} />
    </Routes>
  );
}
function SecurityPanel() {
  const nav = useNavigate(),
    setAuth = useStore((s) => s.setAuth);
  const user = useStore((s) => s.auth),
    sessions = useApi<Row[]>("/auth/sessions"),
    action = useAction();
  return (
    <>
      <p>
        {user?.name} · {user?.email}
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const name = String(new FormData(e.currentTarget).get("name"));
          action.run(async () => {
            await update("/account", "PUT", { name });
            if (user) setAuth({ ...user, name });
          }, "Profile saved");
        }}
      >
        <label>
          Administrator name
          <input name="name" defaultValue={user?.name} maxLength={100} required />
        </label>
        <button disabled={action.busy}>Save profile</button>
      </form>
      <details>
        <summary>Change password</summary>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const values = Object.fromEntries(new FormData(e.currentTarget));
            action.run(async () => {
              await api("/auth/change-password", "POST", values);
              setAuth(null);
              client.clear();
              nav("/admin/login", { replace: true });
            }, "Password changed");
          }}
        >
          <label>
            Current password
            <input autoComplete="current-password" required type="password" name="currentPassword" />
          </label>
          <label>
            New password
            <input
              minLength={10}
              maxLength={72}
              autoComplete="new-password"
              required
              type="password"
              name="newPassword"
            />
          </label>
          <button disabled={action.busy}>Change password</button>
        </form>
      </details>
      <h2>Active sessions</h2>
      <Feedback error={sessions.error || action.error} />
      {sessions.data?.map((row) => (
        <div className="admin-row" key={String(row.id)}>
          {"Expires " + new Date(String(row.expires)).toLocaleString()}
          <button onClick={() => action.run(() => update("/auth/sessions/" + row.id, "DELETE"), "Session revoked")}>
            Revoke
          </button>
        </div>
      ))}
    </>
  );
}
function ProductRoute() {
  const { id } = useParams(),
    nav = useNavigate(),
    cats = useApi<Category[]>("/admin/categories"),
    product = useApi<Product>("/admin/products/" + id, !!id);
  // Wait for the categories too: a select rendered before its options falls back to the first one,
  // and saving would then silently move the product to that category.
  if (!cats.data || (id && !product.data)) return <Feedback error={product.error || cats.error} />;
  return (
    <ProductEditor
      key={id || "new"}
      product={product.data || null}
      cats={cats.data}
      close={() => nav("/admin/products")}
    />
  );
}
function Table({ rows }: { rows: Row[] }) {
  return rows.length ? (
    <div className="overflow">
      <table>
        <thead>
          <tr>
            {Object.keys(rows[0]).map((k) => (
              <th key={k}>{label(k)}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, i) => (
            <tr key={i}>
              {Object.keys(rows[0]).map((k) => (
                <td key={k}>{cell(row[k], k)}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  ) : (
    <p>No records yet.</p>
  );
}
function Records({ path }: { path: string }) {
  const [page, set] = useState(0),
    q = useApi<Row[]>(path + "?page=" + page),
    action = useAction();
  return (
    <>
      <Feedback error={q.error} />
      {path === "/admin/inventory" && (
        <details>
          <summary>Adjust stock</summary>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const form = e.currentTarget,
                f = new FormData(form);
              action.run(async () => {
                await update("/admin/inventory/adjustments", "POST", {
                  variantId: Number(f.get("variant")),
                  delta: Number(f.get("delta")),
                  reason: f.get("reason"),
                });
                form.reset();
              }, "Stock adjusted");
            }}
          >
            <label>
              Variant ID
              <input type="number" min="1" required name="variant" />
            </label>
            <label>
              Quantity to add or subtract
              <input type="number" required name="delta" />
            </label>
            <label>
              Reason
              <input required name="reason" />
            </label>
            <button>Adjust stock</button>
          </form>
        </details>
      )}
      {path === "/admin/subscribers" ? (
        q.data?.map((r) => (
          <div className="admin-row" key={String(r.id)}>
            <span>{r.email}</span>
            <button
              className="secondary"
              onClick={() => {
                if (confirm("Unsubscribe " + r.email + "?"))
                  action.run(() => update(path + "/" + r.id, "DELETE"), "Subscriber removed");
              }}
            >
              Unsubscribe
            </button>
          </div>
        ))
      ) : (
        <Table rows={q.data || []} />
      )}
      <Feedback error={action.error} />
      {path.includes("inventory") && !path.includes("history") && (
        <details>
          <summary>Adjustment history</summary>
          <Records path="/admin/inventory/history" />
        </details>
      )}
      {path === "/admin/messages" &&
        q.data?.map((r) => (
          <details key={String(r.id)}>
            <summary>
              {r.topic} · {r.name} · {r.status}
            </summary>
            <p>{r.email}</p>
            <p>{r.message}</p>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const values = Object.fromEntries(new FormData(e.currentTarget));
                action.run(() => update(path + "/" + r.id, "PUT", values), "Inquiry updated");
              }}
            >
              <label>
                Inquiry status
                <select name="status" defaultValue={String(r.status)}>
                  {["OPEN", "IN_PROGRESS", "CLOSED"].map((v) => (
                    <option key={v}>{v}</option>
                  ))}
                </select>
              </label>
              <label>
                Support notes
                <textarea name="notes" defaultValue={String(r.admin_notes || "")} />
              </label>
              <button disabled={action.busy}>Save inquiry</button>
            </form>
          </details>
        ))}
      {path === "/admin/reviews" &&
        q.data?.map((r) => (
          <form
            className="inline"
            key={String(r.id)}
            onSubmit={(e) => {
              e.preventDefault();
              action.run(
                () => update("/admin/reviews/" + r.id, "PUT", Object.fromEntries(new FormData(e.currentTarget))),
                "Review updated",
              );
            }}
          >
            <span>Review {r.id}</span>
            <select aria-label="Decision" name="status">
              <option>PUBLISHED</option>
              <option>REJECTED</option>
            </select>
            <input name="reason" placeholder="Moderation reason" />
            <button>Apply decision</button>
          </form>
        ))}
      {(page > 0 || (q.data?.length || 0) >= 50) && (
        <div>
          <button disabled={!page} onClick={() => set(page - 1)}>
            Previous
          </button>
          <button onClick={() => set(page + 1)}>Next</button>
        </div>
      )}
    </>
  );
}
function Dashboard() {
  const day = (date: Date) => date.toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
  const today = day(new Date());
  const shift = (base: string, n: number) =>
    new Date(Date.parse(base + "T12:00:00Z") + n * 86400000).toISOString().slice(0, 10);
  const [range, setRange] = useState([shift(today, -29), today]);
  const q = useApi<Record<string, any>>("/admin/dashboard?from=" + range[0] + "&to=" + range[1]);
  return (
    <>
      <Feedback error={q.error} />
      <div className="fields">
        <label>
          Reporting period
          <select
            defaultValue="Last 30 days"
            onChange={(e) => {
              const start = today.slice(0, 8) + "01",
                last = shift(start, -1);
              const presets: Record<string, string[]> = {
                Today: [today, today],
                Yesterday: [shift(today, -1), shift(today, -1)],
                "Last 7 days": [shift(today, -6), today],
                "Last 30 days": [shift(today, -29), today],
                "This month": [start, today],
                "Last month": [last.slice(0, 8) + "01", last],
              };
              if (presets[e.target.value]) setRange(presets[e.target.value]);
            }}
          >
            {["Today", "Yesterday", "Last 7 days", "Last 30 days", "This month", "Last month", "Custom"].map((p) => (
              <option key={p}>{p}</option>
            ))}
          </select>
        </label>
        {["From", "To"].map((p, i) => (
          <label key={p}>
            {p}
            <input
              type="date"
              value={range[i]}
              onChange={(e) => {
                if (e.target.value) setRange(range.map((v, j) => (j === i ? e.target.value : v)));
              }}
            />
          </label>
        ))}
      </div>
      <div className="inline">
        <Link to="/admin/products/new">Create product</Link>
        <Link to="/admin/orders">Manage orders</Link>
      </div>
      <div className="metrics">
        {[
          "grossSales",
          "revenue",
          "averageOrderValue",
          "refundAmount",
          "refunds",
          "paidOrders",
          "cancelled",
          "newCustomers",
          "activeProducts",
          "outOfStock",
          "orders",
          "customers",
          "products",
          "pending",
          "lowStock",
        ].map((k) => (
          <div key={k}>
            <span>{k === "revenue" ? "Net sales" : k.replace(/([A-Z])/g, " $1")}</span>
            <h2>
              {["grossSales", "revenue", "averageOrderValue", "refundAmount"].includes(k)
                ? rupees(q.data?.[k])
                : (q.data?.[k] ?? "…")}
            </h2>
          </div>
        ))}
      </div>
      <h2>Net sales by order date</h2>
      {q.data?.sales?.length ? (
        q.data.sales.map((r: Row) => (
          <p key={String(r.day)}>
            {r.day}{" "}
            <meter value={Number(r.revenue)} max={Math.max(...q.data!.sales.map((v: Row) => Number(v.revenue)))} />{" "}
            {rupees(Number(r.revenue))}
          </p>
        ))
      ) : (
        <p>No recorded sales.</p>
      )}
      <h2>Recent orders</h2>
      <Table rows={q.data?.recentOrders || []} />
      <h2>Orders by day</h2>
      <Table rows={q.data?.sales || []} />
      <h2>Order status distribution</h2>
      <Table rows={q.data?.distribution || []} />
      <h2>Top categories</h2>
      <Table rows={q.data?.categories || []} />
      <h2>Best sellers</h2>
      <Table rows={q.data?.bestSellers || []} />
    </>
  );
}
function categoryPayload(form: HTMLFormElement) {
  const fields = new FormData(form);
  return {
    ...Object.fromEntries(fields),
    displayOrder: Number(fields.get("displayOrder")),
    active: fields.has("active"),
  };
}

function CategoryDetails({ category }: { category?: Category }) {
  return (
    <>
      <label>
        Description
        <textarea name="description" defaultValue={category?.description} />
      </label>
      <label>
        Image URL
        <input name="image" defaultValue={category?.image} />
      </label>
      <label>
        Display order
        <input type="number" name="displayOrder" defaultValue={category?.display_order ?? 0} />
      </label>
      <label>
        <input name="active" type="checkbox" defaultChecked={category?.active ?? true} /> Visible category
      </label>
    </>
  );
}

function TermEditor() {
  type Term = { id: number; name: string; kind: string; products: string };
  const rows = useApi<Term[]>("/admin/terms"),
    action = useAction();
  const [edit, setEdit] = useState<Term | null>(null);
  return (
    <section>
      <h2>Fragrance families and tags</h2>
      <Feedback error={rows.error || action.error} />
      <form
        key={edit?.id ?? "new"}
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            fields = new FormData(form);
          action.run(async () => {
            await update("/admin/terms" + (edit ? "/" + edit.id : ""), edit ? "PUT" : "POST", {
              kind: edit?.kind ?? fields.get("kind"),
              name: fields.get("name"),
              products: String(fields.get("products"))
                .split(",")
                .map((v) => v.trim())
                .filter(Boolean)
                .map(Number),
            });
            form.reset();
            setEdit(null);
          }, "Taxonomy saved");
        }}
      >
        <label>
          Type
          <select name="kind" defaultValue={edit?.kind} disabled={!!edit}>
            <option value="FAMILY">Fragrance family</option>
            <option value="TAG">Product tag</option>
          </select>
        </label>
        <label>
          Name
          <input required maxLength={100} name="name" defaultValue={edit?.name} />
        </label>
        <label>
          Associated product IDs, separated by commas
          <input name="products" defaultValue={edit?.products} pattern=" *[0-9]+( *, *[0-9]+)* *" />
        </label>
        <button disabled={action.busy}>Save taxonomy</button>
        {edit && (
          <button type="button" onClick={() => setEdit(null)}>
            Cancel
          </button>
        )}
      </form>
      {rows.data?.map((row) => (
        <div className="admin-row" key={row.id}>
          {row.name} · {row.kind}
          <button onClick={() => setEdit(row)}>Edit</button>
          <button
            onClick={() => {
              if (confirm("Delete " + row.name + "?"))
                action.run(() => update("/admin/terms/" + row.id, "DELETE"), "Taxonomy deleted");
            }}
          >
            Delete
          </button>
        </div>
      ))}
    </section>
  );
}

function Products({ categoriesOnly = false }: { categoriesOnly?: boolean }) {
  const nav = useNavigate(),
    [selected, select] = useState<Id[]>([]);
  const [query, setQuery] = useState(""),
    [status, filter] = useState(""),
    [page, setPage] = useState(0),
    [category, setCategory] = useState(""),
    [collection, setCollection] = useState(""),
    [stock, setStock] = useState(""),
    [sort, setSort] = useState("newest"),
    term = useDebounced(query),
    q = useApi<Page<Product>>(
      "/admin/products?" +
        new URLSearchParams({ limit: "24", q: term, status, category, collection, stock, sort, page: String(page) }),
      !categoriesOnly,
      true,
    ),
    collections = useApi<Category[]>("/admin/collections", !categoriesOnly),
    cats = useApi<Category[]>("/admin/categories"),
    a = useAction();
  return (
    <>
      <div className="inline">
        {!categoriesOnly && (
          <Link className="button" to="/admin/products/new">
            New product
          </Link>
        )}
        <details>
          <summary>Add category</summary>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const f = categoryPayload(e.currentTarget);
              a.run(() => update("/admin/categories", "POST", f), "Category saved");
            }}
          >
            <label>
              Category name
              <input name="name" required placeholder="Category name" />
            </label>
            <label>
              URL slug
              <input
                name="slug"
                required
                placeholder="category-slug"
                pattern="[a-z0-9]+(-[a-z0-9]+)*"
                title="Lowercase letters and numbers, joined by hyphens"
              />
            </label>
            <CategoryDetails />
            <button>Save category</button>
          </form>
        </details>
      </div>
      {!categoriesOnly && (
        <div className="inline">
          <button className="secondary" disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </button>
          <button
            className="secondary"
            disabled={(page + 1) * 24 >= (q.data?.total || 0)}
            onClick={() => setPage(page + 1)}
          >
            Next
          </button>
        </div>
      )}
      {categoriesOnly && <TermEditor />}
      <details>
        <summary>Manage categories</summary>
        {cats.data?.map((c) => (
          <form
            className="inline"
            key={c.id}
            onSubmit={(e) => {
              e.preventDefault();
              const values = categoryPayload(e.currentTarget);
              a.run(() => update("/admin/categories/" + c.id, "PUT", values), "Category updated");
            }}
          >
            <input name="name" aria-label="Category name" defaultValue={c.name} required />
            <input name="slug" aria-label="Category URL" defaultValue={c.slug} required />
            <CategoryDetails category={c} />
            <button>Save</button>
            <button
              type="button"
              className="secondary"
              onClick={() => {
                if (confirm("Delete " + c.name + "?"))
                  a.run(() => update("/admin/categories/" + c.id, "DELETE"), "Category deleted");
              }}
            >
              Delete
            </button>
          </form>
        ))}
      </details>
      {!categoriesOnly && (
        <div className="fields">
          <label>
            Search products
            <input
              value={query}
              onChange={(e) => {
                setQuery(e.target.value);
                setPage(0);
              }}
            />
          </label>
          <label>
            Category
            <select
              value={category}
              onChange={(e) => {
                setCategory(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All categories</option>
              {cats.data?.map((c) => (
                <option key={c.id} value={c.slug}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Collection
            <select
              value={collection}
              onChange={(e) => {
                setCollection(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All collections</option>
              {collections.data?.map((c) => (
                <option key={c.id} value={c.slug}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Stock
            <select
              value={stock}
              onChange={(e) => {
                setStock(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All stock levels</option>
              <option value="AVAILABLE">In stock</option>
              <option value="LOW">Low stock</option>
              <option value="OUT">Out of stock</option>
            </select>
          </label>
          <label>
            Sort products
            <select
              value={sort}
              onChange={(e) => {
                setSort(e.target.value);
                setPage(0);
              }}
            >
              {[
                ["newest", "Newest"],
                ["price-asc", "Lowest price"],
                ["price-desc", "Highest price"],
                ["best-selling", "Best selling"],
                ["popularity", "Popularity"],
              ].map(([v, label]) => (
                <option key={v} value={v}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Publication status
            <select
              value={status}
              onChange={(e) => {
                filter(e.target.value);
                setPage(0);
              }}
            >
              {["", "ACTIVE", "DRAFT", "ARCHIVED"].map((v) => (
                <option key={v} value={v}>
                  {v || "All statuses"}
                </option>
              ))}
            </select>
          </label>
        </div>
      )}
      <Feedback error={q.error || a.error} />
      {!categoriesOnly && (
        <div className="inline">
          {["ACTIVE", "ARCHIVED"].map((status) => (
            <button
              key={status}
              disabled={selected.length === 0 || a.busy}
              onClick={() => {
                if (status === "ARCHIVED" && !confirm("Archive " + selected.length + " products?")) return;
                a.run(async () => {
                  await update("/admin/products/publication", "POST", {
                    ids: selected,
                    status,
                  });
                  select([]);
                }, "Publication updated");
              }}
            >
              {status === "ACTIVE" ? "Publish" : "Archive"} selected ({selected.length})
            </button>
          ))}
        </div>
      )}
      {!categoriesOnly &&
        q.data?.items.map((p) => (
          <div className="admin-row" key={p.id}>
            <input
              type="checkbox"
              aria-label={"Select " + p.name}
              checked={selected.includes(p.id)}
              onChange={(e) => select(e.target.checked ? [...selected, p.id] : selected.filter((id) => id !== p.id))}
            />
            <strong>{p.name}</strong>
            <span>
              {statusLabel(p.status)} · {rupees(p.price)}
            </span>
            <button className="secondary" onClick={() => nav("/admin/products/" + p.id + "/edit")}>
              Edit
            </button>
            <button
              className="textbtn"
              onClick={() => {
                if (confirm("Archive " + p.name + "?"))
                  a.run(() => update("/admin/products/" + p.id, "DELETE"), "Product archived");
              }}
            >
              Archive
            </button>
          </div>
        ))}
    </>
  );
}
function ProductEditor({ product: p, cats, close }: { product: Product | null; cats: Category[]; close: () => void }) {
  const attributes = [
    "Short description",
    "Fragrance family",
    "Top notes",
    "Middle notes",
    "Base notes",
    "Wick type",
    "Ingredients",
    "Care instructions",
    "Safety instructions",
    "Tags",
  ];
  const [alt, setAlt] = useState<Record<string, string>>(
    Object.fromEntries((p?.images || []).map((url, i) => [url, p?.altText?.[i] || ""])),
  );
  const [images, setImages] = useState(p?.images.join("\n") || ""),
    [variants, setVariants] = useState<(Omit<Variant, "id"> & { id?: Id; originalStock?: number })[]>(
      p?.variants.map((v) => ({ ...v, originalStock: v.stock })) || [
        {
          id: undefined as Id | undefined,
          name: "Classic",
          price: 0,
          stock: 0,
        },
      ],
    ),
    a = useAction();
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        a.run(async () => {
          await update("/admin/products" + (p ? "/" + p.id : ""), p ? "PUT" : "POST", {
            ...Object.fromEntries(f),
            categoryId: Number(f.get("categoryId")),
            featured: f.has("featured"),
            customizable: f.has("customizable"),
            comparePrice: f.get("comparePrice") || null,
            specifications: Object.fromEntries(attributes.map((k) => [k, f.get("spec." + k) || ""])),
            altText: images
              .split("\n")
              .filter(Boolean)
              .map((url) => alt[url] || ""),
            images: images.split("\n").filter(Boolean),
            variants,
          });
          close();
        }, "Product saved");
      }}
    >
      <h2>{p ? "Edit product" : "New product"}</h2>
      <div className="fields">
        {(
          [
            "name",
            "slug",
            "description",
            "fragrance",
            "waxType",
            "burnTime",
            "weight",
            "dimensions",
            "comparePrice",
            "seoTitle",
            "seoDescription",
          ] as const
        ).map((k) => (
          <label key={k} className={k === "description" ? "wide" : undefined}>
            {label(k)}
            {k === "description" ? (
              <textarea name={k} defaultValue={p?.[k] || ""} required rows={4} />
            ) : (
              <input
                name={k}
                type={k === "comparePrice" ? "number" : "text"}
                pattern={k === "slug" ? "[a-z0-9]+(-[a-z0-9]+)*" : undefined}
                title={k === "slug" ? "Lowercase letters and numbers, joined by hyphens" : undefined}
                min={k === "comparePrice" ? 0 : undefined}
                step={k === "comparePrice" ? "0.01" : undefined}
                defaultValue={p?.[k] || ""}
                required={["name", "slug", "description", "fragrance", "waxType"].includes(k)}
              />
            )}
          </label>
        ))}
        <label>
          Publication status
          <select name="status" defaultValue={p?.status || "DRAFT"}>
            {["DRAFT", "ACTIVE", "ARCHIVED"].map((v) => (
              <option key={v}>{v}</option>
            ))}
          </select>
        </label>
        <label>
          Category
          <select name="categoryId" defaultValue={p?.categoryId}>
            {cats.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </label>
      </div>
      <label>
        <input type="checkbox" name="featured" defaultChecked={p?.featured} /> Featured
      </label>
      <label>
        <input type="checkbox" name="customizable" defaultChecked={p?.customizable} /> Personalized label
      </label>
      <label>
        Images, one URL per line
        <textarea required value={images} onChange={(e) => setImages(e.target.value)} />
      </label>
      <label>
        Upload photo
        <input
          type="file"
          accept="image/jpeg,image/png"
          onChange={(e) => {
            const file = e.target.files?.[0];
            if (file)
              a.run(async () => {
                const f = new FormData();
                f.append("file", file);
                const r = await api<{ url: string }>("/admin/images", "POST", f);
                setImages((old) => [old, r.url].filter(Boolean).join("\n"));
              });
          }}
        />
      </label>
      <div className="fields">
        {images
          .split("\n")
          .filter(Boolean)
          .map((url, i) => (
            <div key={url + i}>
              <img width={100} height={100} src={url} alt={alt[url] || "Product preview"} />
              <label>
                Photo description
                <input value={alt[url] || ""} onChange={(e) => setAlt({ ...alt, [url]: e.target.value })} />
              </label>
              <button
                type="button"
                disabled={!i}
                onClick={() => setImages([url, ...images.split("\n").filter((v) => v && v !== url)].join("\n"))}
              >
                Make primary
              </button>
              <button
                type="button"
                onClick={() =>
                  setImages(
                    images
                      .split("\n")
                      .filter((_, n) => n !== i)
                      .join("\n"),
                  )
                }
              >
                Remove image
              </button>
            </div>
          ))}
      </div>
      <details>
        <summary>Candle specifications</summary>
        {attributes.map((k) => (
          <label key={k}>
            {k}
            <textarea name={"spec." + k} defaultValue={p?.specifications?.[k] || ""} maxLength={3000} />
          </label>
        ))}
      </details>
      <h3>Variants</h3>
      {variants.map((v, i) => (
        <div className="fields" key={i}>
          {(["name", "price", "stock"] as const).map((k) => (
            <label key={k}>
              {k === "name" ? "Variant name" : label(k)}
              <input
                type={k === "name" ? "text" : "number"}
                min={k === "price" ? 0.01 : 0}
                step={k === "price" ? 0.01 : 1}
                required
                value={v[k]}
                onChange={(e) =>
                  setVariants(
                    variants.map((x, j) =>
                      j !== i
                        ? x
                        : {
                            ...x,
                            [k]: k === "name" ? e.target.value : +e.target.value,
                          },
                    ),
                  )
                }
              />
            </label>
          ))}
          <details>
            <summary>SKU, pricing and inventory details</summary>
            {(["sku", "size", "weight", "originalPrice", "costPrice", "lowStockThreshold"] as const).map((key) => {
              const numeric = ["originalPrice", "costPrice", "lowStockThreshold"].includes(key);
              return (
                <label key={key}>
                  {
                    {
                      sku: "SKU",
                      size: "Size label",
                      weight: "Weight",
                      originalPrice: "Original price",
                      costPrice: "Cost price",
                      lowStockThreshold: "Low-stock threshold",
                    }[key]
                  }
                  <input
                    type={numeric ? "number" : "text"}
                    min={0}
                    step={key === "lowStockThreshold" ? 1 : 0.01}
                    value={v[key] ?? ""}
                    onChange={(e) => {
                      const value = e.target.value;
                      setVariants(
                        variants.map((row, j) =>
                          j === i ? { ...row, [key]: value ? (numeric ? Number(value) : value) : undefined } : row,
                        ),
                      );
                    }}
                  />
                </label>
              );
            })}
            <label>
              Variant image
              <select
                value={v.image || ""}
                onChange={(e) =>
                  setVariants(variants.map((row, j) => (j === i ? { ...row, image: e.target.value } : row)))
                }
              >
                <option value="">Primary product image</option>
                {images
                  .split("\n")
                  .filter(Boolean)
                  .map((url) => (
                    <option key={url} value={url}>
                      {url}
                    </option>
                  ))}
              </select>
            </label>
          </details>
          {variants.length > 1 && (
            <button type="button" className="textbtn" onClick={() => setVariants(variants.filter((_, j) => j !== i))}>
              Remove variant
            </button>
          )}
        </div>
      ))}
      <div className="inline">
        <button
          type="button"
          className="secondary"
          onClick={() => setVariants([...variants, { id: undefined, name: "", price: 0, stock: 0 }])}
        >
          Add variant
        </button>
        <button disabled={a.busy}>Save product</button>
        <button type="button" className="secondary" onClick={close}>
          Close
        </button>
      </div>
      <Feedback error={a.error} />
    </form>
  );
}
function Orders() {
  const [q, search] = useState(""),
    [filters, setFilters] = useState<Record<string, string>>({}),
    [page, setPage] = useState(0),
    { id = "" } = useParams(),
    nav = useNavigate(),
    term = useDebounced(q),
    rows = useApi<Page<Order>>(
      "/admin/orders?" + new URLSearchParams({ q: term, page: String(page), ...filters }),
      true,
      true,
    ),
    detail = useApi<Order>("/admin/orders/" + id, !!id),
    a = useAction();
  return (
    <>
      <div className="inline">
        <input
          placeholder="Order number or email"
          aria-label="Search orders"
          value={q}
          onChange={(e) => {
            search(e.target.value);
            setPage(0);
          }}
        />
        {Object.entries({
          orderStatus: ["CREATED", "CONFIRMED", "PROCESSING", "COMPLETED", "CANCELLED"],
          paymentStatus: ["PENDING", "AUTHORIZED", "PAID", "FAILED", "PARTIALLY_REFUNDED", "REFUNDED"],
          fulfillmentStatus: ["UNFULFILLED", "PACKING", "SHIPPED", "OUT_FOR_DELIVERY", "DELIVERED", "RETURNED"],
          sort: ["newest", "oldest", "total-asc", "total-desc"],
        }).map(([key, options]) => (
          <label key={key}>
            {
              (
                {
                  orderStatus: "Order status",
                  paymentStatus: "Payment status",
                  fulfillmentStatus: "Fulfillment status",
                  sort: "Sort orders",
                } as Record<string, string>
              )[key]
            }
            <select
              value={filters[key] || (key === "sort" ? "newest" : "")}
              onChange={(e) => {
                setFilters({ ...filters, [key]: e.target.value });
                setPage(0);
              }}
            >
              {key !== "sort" && <option value="">All</option>}
              {options.map((v) => (
                <option key={v} value={v}>
                  {v.replaceAll("_", " ").replaceAll("-", " ")}
                </option>
              ))}
            </select>
          </label>
        ))}
        {["from", "to"].map((key) => (
          <label key={key}>
            {key === "from" ? "From date" : "Through date"}
            <input
              type="date"
              value={filters[key] || ""}
              onChange={(e) => {
                setFilters({ ...filters, [key]: e.target.value });
                setPage(0);
              }}
            />
          </label>
        ))}
      </div>
      <Feedback error={rows.error || detail.error || a.error} />
      {rows.data?.items.map((o) => (
        <button
          className="admin-row secondary"
          key={o.id}
          onClick={() => nav("/admin/orders/" + o.id)}
          title={"Order " + o.id}
        >
          {/* Full ID stays in the accessible name so pasted IDs can be matched. */}
          <span className="sr-only">Order {o.id} </span>
          <span aria-hidden="true">{shortId(o.id)}</span> ·{" "}
          {new Date(o.createdAt).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })} · {o.email} ·{" "}
          {statusLabel(o.status)} · {o.paymentMethod === "COD" ? "Cash on delivery" : "Razorpay"} · {rupees(o.total)}
        </button>
      ))}
      {rows.data && !rows.data.items.length && (
        <p>{q || Object.values(filters).some(Boolean) ? "No orders match these filters." : "No orders yet."}</p>
      )}
      <div className="inline">
        <button disabled={!page} onClick={() => setPage(page - 1)}>
          Previous
        </button>
        <button disabled={(page + 1) * 30 >= (rows.data?.total || 0)} onClick={() => setPage(page + 1)}>
          Next
        </button>
      </div>
      {id && detail.data && (
        <div className="panel">
          <h2>Order {shortId(id)}</h2>
          <p>
            {detail.data.email} · {statusLabel(detail.data.orderStatus)} · Payment{" "}
            {statusLabel(detail.data.financialStatus).toLowerCase()} · Fulfillment{" "}
            {statusLabel(detail.data.fulfillmentStatus).toLowerCase()} ·{" "}
            {detail.data.paymentMethod === "COD" ? "Cash on delivery" : "Razorpay"}
          </p>
          <div className="fields">
            {(["shippingAddress", "billingAddress"] as const).map((k) => {
              const ad = detail.data?.[k];
              return (
                ad && (
                  <address key={k}>
                    <strong>{k === "shippingAddress" ? "Ship to" : "Bill to"}</strong>
                    <br />
                    {ad.name}
                    <br />
                    {ad.line1} {ad.line2}
                    <br />
                    {ad.city}, {ad.state} {ad.pin}
                    <br />
                    {ad.phone}
                  </address>
                )
              );
            })}
          </div>
          {detail.data.paymentMethod === "RAZORPAY" && detail.data.status === "DELIVERED" && (
            <PartialRefundForm key={id} id={id} />
          )}
          {detail.data.partialRefunds?.map((r) => (
            <div className="admin-row" key={r.id}>
              {rupees(r.amount)} · {r.reason} · {statusLabel(r.status)}
              {r.status === "REQUESTED" && (
                <button
                  disabled={a.busy}
                  onClick={() =>
                    a.run(
                      () => update("/admin/orders/" + id + "/partial-refunds/" + r.id + "/submit", "POST"),
                      "Refund submitted",
                    )
                  }
                >
                  Submit to Razorpay
                </button>
              )}
            </div>
          ))}
          <div className="overflow">
            <table>
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Variant</th>
                  <th>Label text</th>
                  <th>SKU</th>
                  <th>Qty</th>
                  <th>Price</th>
                  <th>Line total</th>
                </tr>
              </thead>
              <tbody>
                {(detail.data.items || []).map((item, i) => {
                  const raw = item as unknown as Row;
                  return (
                    <tr key={i}>
                      <td>{item.name}</td>
                      <td>{item.variantName}</td>
                      <td>{item.inscription || "—"}</td>
                      <td>{cell(raw.skuSnapshot ?? raw.sku_snapshot ?? raw.sku)}</td>
                      <td>{item.quantity}</td>
                      <td>{rupees(item.price)}</td>
                      <td>{rupees(item.price * item.quantity)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <dl>
            {(["subtotal", "discount", "shipping", "giftWrapFee", "tax", "total"] as const).map((key) => (
              <div key={key}>
                <dt>
                  {
                    {
                      subtotal: "Subtotal",
                      discount: "Discount",
                      shipping: "Shipping",
                      giftWrapFee: "Gift wrapping",
                      tax: "Tax",
                      total: "Total",
                    }[key]
                  }
                </dt>
                <dd>
                  {key === "discount" && Number(detail.data?.discount) > 0 ? "−" : ""}
                  {rupees(detail.data?.[key] ?? 0)}
                </dd>
              </div>
            ))}
          </dl>
          {detail.data.giftMessage && <p>Gift message · {detail.data.giftMessage}</p>}
          {detail.data.trackingNumber && (
            <p>
              {detail.data.carrier} · {detail.data.trackingNumber}
            </p>
          )}
          <h3>Order timeline</h3>
          <ol>
            {detail.data.timeline?.map((event, i) => (
              <li key={i}>
                {new Date(event.created_at).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })} ·{" "}
                {statusLabel(event.status)}
              </li>
            ))}
          </ol>
          <h3>Internal notes</h3>
          {detail.data.supportNotes?.map((note, i) => (
            <p key={i}>
              {note.body}
              <br />
              <small>
                {note.author} ·{" "}
                {new Date(note.created_at).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })}
              </small>
            </p>
          ))}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const form = e.currentTarget,
                body = new FormData(form).get("body");
              a.run(async () => {
                await update("/admin/orders/" + id + "/notes", "POST", { body });
                form.reset();
              }, "Internal note added");
            }}
          >
            <label>
              New internal note
              <textarea required name="body" maxLength={1500} />
            </label>
            <button disabled={a.busy}>Add note</button>
          </form>
          {!!detail.data.allowedTransitions?.length && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const f = Object.fromEntries(new FormData(e.currentTarget));
                if (f.status === "CANCELLED" && !confirm("Cancel this order and release its stock?")) return;
                a.run(() => update("/admin/orders/" + id + "/status", "PUT", f), "Order updated");
              }}
            >
              <label>
                Status
                <select name="status">
                  {detail.data.allowedTransitions.map((v) => (
                    <option key={v} value={v}>
                      {statusLabel(v)}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Carrier
                <input name="carrier" />
              </label>
              <label>
                Tracking number
                <input name="trackingNumber" />
              </label>
              <label>
                Courier tracking URL
                <input name="trackingUrl" type="url" placeholder="https://" />
              </label>
              <button disabled={a.busy}>Update order</button>
            </form>
          )}
          <div className="inline">
            {["invoice", "packing-slip"].map((doc) => (
              <button
                key={doc}
                className="secondary"
                onClick={() =>
                  a.run(() => downloadDocument("/admin/orders/" + id + "/" + doc, doc + "-" + id + ".txt"))
                }
              >
                Download {doc.replace("-", " ")}
              </button>
            ))}
            {detail.data.status === "REFUND_INITIATED" && (
              <button
                onClick={() =>
                  a.run(async () => {
                    if (detail.data?.paymentMethod === "COD") {
                      const reference = prompt("Enter the completed reimbursement reference");
                      if (reference) await update("/admin/orders/" + id + "/cod-reimbursement", "POST", { reference });
                    } else await update("/admin/orders/" + id + "/refund", "POST");
                  })
                }
              >
                Process refund
              </button>
            )}
          </div>
        </div>
      )}
    </>
  );
}
function Settings() {
  const q = useApi<Options>("/admin/settings"),
    a = useAction();
  return (
    <>
      <Feedback error={q.error || a.error} />
      {q.data && (
        <form
          className="narrow"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(
              () =>
                update("/admin/settings", "PUT", {
                  ...Object.fromEntries(f),
                  codEnabled: f.has("codEnabled"),
                  onlineEnabled: f.has("onlineEnabled"),
                }),
              "Settings saved",
            );
          }}
        >
          {(["standardFee", "expressFee", "giftWrapFee", "freeShippingThreshold", "taxRate"] as const).map((k) => (
            <label key={k}>
              {label(k)}
              <input name={k} type="number" required min="0" step=".01" defaultValue={q.data![k]} />
            </label>
          ))}
          <label>
            <input name="codEnabled" type="checkbox" defaultChecked={q.data.codEnabled} /> Enable COD
          </label>
          <label>
            <input type="checkbox" name="onlineEnabled" defaultChecked={q.data.onlineEnabled} /> Enable Razorpay
            checkout
          </label>
          <p>Online payment {q.data.onlineAvailable ? "available" : "unavailable"}</p>
          <button>Save configuration</button>
        </form>
      )}
      <Zones />
    </>
  );
}
function Zones() {
  const q = useApi<Row[]>("/admin/delivery-zones"),
    a = useAction();
  return (
    <details>
      <summary>Delivery zones</summary>
      <Table rows={q.data || []} />
      <p>The longest matching PIN prefix determines delivery availability.</p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const f = new FormData(e.currentTarget);
          a.run(
            () =>
              update("/admin/delivery-zones", "POST", {
                prefix: f.get("prefix"),
                estimate: f.get("estimate"),
                enabled: f.has("enabled"),
              }),
            "Delivery zone saved",
          );
        }}
      >
        <label>
          PIN prefix
          <input name="prefix" pattern="[1-9][0-9]{0,5}" required />
        </label>
        <label>
          Delivery estimate
          <input name="estimate" required />
        </label>
        <label>
          <input name="enabled" type="checkbox" defaultChecked /> Serviceable
        </label>
        <button>Save zone</button>
        <Feedback error={q.error || a.error} />
      </form>
    </details>
  );
}
/** Lists administrators and lets a signed-in admin create another one. */
function Team() {
  const admins = useApi<Row[]>("/admin/team"),
    action = useAction();
  return (
    <>
      <Feedback error={admins.error || action.error} />
      {admins.data?.map((admin) => (
        <div className="admin-row" key={String(admin.id)}>
          <span>
            <b>{admin.name}</b>
            <br />
            <small>{admin.email}</small>
          </span>
          <small>{admin.active ? "Added " + cell(admin.createdAt, "createdAt") : "Inactive"}</small>
        </div>
      ))}
      <h2>Add an administrator</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            values = Object.fromEntries(new FormData(form));
          action.run(async () => {
            await update("/admin/team", "POST", values);
            form.reset();
          }, "Administrator created");
        }}
      >
        <label>
          Name
          <input name="name" maxLength={100} required />
        </label>
        <label>
          Email
          <input name="email" type="email" maxLength={254} autoComplete="off" required />
        </label>
        <label>
          Password (at least 14 characters)
          <input name="password" type="password" minLength={14} maxLength={72} autoComplete="new-password" required />
        </label>
        <button disabled={action.busy}>Create administrator</button>
      </form>
    </>
  );
}
function Customers() {
  const [term, setTerm] = useState(""),
    { id } = useParams(),
    nav = useNavigate(),
    details = useApi<Row>("/admin/customers/" + id, !!id),
    selected = details.data,
    [page, setPage] = useState(0),
    settled = useDebounced(term),
    q = useApi<Row[]>("/admin/customers?q=" + encodeURIComponent(settled) + "&page=" + page, true, true),
    orders = useApi<Page<Order>>("/admin/customers/" + selected?.id + "/orders", !!selected),
    a = useAction();
  return (
    <>
      <input
        aria-label="Customer search"
        placeholder="Search customers"
        value={term}
        onChange={(e) => {
          setTerm(e.target.value);
          setPage(0);
        }}
      />
      <Feedback error={q.error || details.error || a.error} />
      {q.data?.map((r) => (
        <button className="secondary admin-row" key={String(r.id)} onClick={() => nav("/admin/customers/" + r.id)}>
          {r.name} · {r.email}
        </button>
      ))}
      {(page > 0 || q.data?.length === 50) && (
        <div className="inline">
          <button disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </button>
          <button disabled={q.data?.length !== 50} onClick={() => setPage(page + 1)}>
            Next
          </button>
        </div>
      )}
      {selected && (
        <form
          key={String(selected.id)}
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(
              () =>
                update("/admin/customers/" + selected.id, "PUT", {
                  active: f.has("active"),
                  notes: f.get("notes"),
                }),
              "Customer updated",
            );
          }}
        >
          <label>
            <input name="active" type="checkbox" defaultChecked={!!selected.active} /> Active account
          </label>
          <label>
            Support notes
            <textarea name="notes" defaultValue={String(selected.support_notes || "")} />
          </label>
          <button>Save customer</button>
          <Table rows={(orders.data?.items || []) as unknown as Row[]} />
        </form>
      )}
    </>
  );
}
function Coupons() {
  const a = useAction(),
    [type, setType] = useState("PERCENT"),
    cats = useApi<Category[]>("/admin/categories"),
    collections = useApi<Category[]>("/admin/collections"),
    products = useApi<Page<Product>>("/admin/products?limit=100");
  const scope = (name: string, title: string, rows?: { id: Id; name: string }[]) => (
    <label>
      {title}
      <select name={name} defaultValue="">
        <option value="">Any</option>
        {rows?.map((r) => (
          <option key={r.id} value={r.id}>
            {r.name}
          </option>
        ))}
      </select>
    </label>
  );
  return (
    <>
      <Records path="/admin/coupons" />
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            f = new FormData(form),
            text = (k: string) => String(f.get(k) ?? "").trim(),
            num = (k: string) => (text(k) ? Number(text(k)) : null),
            when = (k: string) => (text(k) ? new Date(text(k)).toISOString() : null);
          const body = {
            code: text("code").toUpperCase(),
            type,
            // Free-shipping coupons ignore the value, but the API requires a positive one.
            value: type === "FREE_SHIPPING" ? 1 : num("value"),
            minOrder: num("minOrder") ?? 0,
            maxDiscount: type === "PERCENT" ? num("maxDiscount") : null,
            usageLimit: num("usageLimit"),
            perCustomerLimit: num("perCustomerLimit"),
            categoryId: num("categoryId"),
            productId: num("productId"),
            collectionId: num("collectionId"),
            startsAt: when("startsAt"),
            expiresAt: when("expiresAt"),
            active: f.has("active"),
            firstOrder: f.has("firstOrder"),
          };
          a.run(async () => {
            await update("/admin/coupons", "POST", body);
            form.reset();
            setType("PERCENT");
          }, "Coupon saved");
        }}
      >
        <h2>Create or update coupon</h2>
        <p>Saving an existing code updates that coupon.</p>
        <div className="fields">
          <label>
            {label("code")}
            <input
              name="code"
              required
              pattern="[A-Za-z0-9_\-]{2,32}"
              title="2 to 32 letters, numbers, hyphens or underscores"
              style={{ textTransform: "uppercase" }}
            />
          </label>
          <label>
            Discount type
            <select name="type" value={type} onChange={(e) => setType(e.target.value)}>
              <option value="PERCENT">Percentage off</option>
              <option value="FIXED">Fixed amount off (₹)</option>
              <option value="FREE_SHIPPING">Free shipping</option>
            </select>
          </label>
          {type !== "FREE_SHIPPING" && (
            <label>
              {type === "PERCENT" ? "Discount (%)" : "Discount (₹)"}
              <input
                name="value"
                type="number"
                required
                min="0.01"
                max={type === "PERCENT" ? 100 : undefined}
                step="0.01"
              />
            </label>
          )}
          <label>
            {label("minOrder")}
            <input name="minOrder" type="number" min="0" step="0.01" defaultValue={0} required />
          </label>
          {type === "PERCENT" && (
            <label>
              {label("maxDiscount")}
              <input name="maxDiscount" type="number" min="0" step="0.01" placeholder="No cap" />
            </label>
          )}
          <label>
            {label("usageLimit")}
            <input name="usageLimit" type="number" min="1" step="1" placeholder="Unlimited" />
          </label>
          <label>
            {label("perCustomerLimit")}
            <input name="perCustomerLimit" type="number" min="1" step="1" placeholder="Unlimited" />
          </label>
          {scope("categoryId", "Only for category", cats.data)}
          {scope("collectionId", "Only for collection", collections.data)}
          {scope("productId", "Only for product", products.data?.items)}
          <label>
            {label("startsAt")}
            <input name="startsAt" type="datetime-local" />
          </label>
          <label>
            {label("expiresAt")}
            <input name="expiresAt" type="datetime-local" />
          </label>
        </div>
        <label>
          <input name="active" type="checkbox" defaultChecked /> Active
        </label>
        <label>
          <input type="checkbox" name="firstOrder" /> First customer order only
        </label>
        <button disabled={a.busy}>Save coupon</button>
        <Feedback error={a.error} />
      </form>
    </>
  );
}
function StudioSettings() {
  const q = useApi<Record<string, string>>("/admin/studio"),
    a = useAction();
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        const f = Object.fromEntries(new FormData(e.currentTarget));
        a.run(() => update("/admin/studio", "PUT", f), "Storefront updated");
      }}
    >
      {Object.entries(q.data || {}).map(([k, v]) => (
        <label key={k}>
          {k.replace(/[A-Z]/g, (letter) => " " + letter.toLowerCase())}
          <input
            name={k}
            defaultValue={v}
            required={["storeName", "heroHeading", "heroSubheading", "heroImage", "emailSubject", "emailBody"].includes(
              k,
            )}
          />
        </label>
      ))}
      <button disabled={a.busy || !q.data}>Save studio settings</button>
      <Feedback error={q.error || a.error} />
    </form>
  );
}

function CollectionsEditor() {
  const rows = useApi<Row[]>("/admin/collections"),
    products = useApi<Page<Product>>("/admin/products?limit=100"),
    action = useAction(),
    [edit, setEdit] = useState<Row | null>(null);
  return (
    <>
      <Feedback error={rows.error || action.error} />
      <form
        key={String(edit?.id || "new")}
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            f = new FormData(form);
          action.run(async () => {
            await update("/admin/collections" + (edit ? "/" + edit.id : ""), edit ? "PUT" : "POST", {
              ...Object.fromEntries(f),
              active: f.has("active"),
              featured: f.has("featured"),
              startsOn: f.get("startsOn") || null,
              endsOn: f.get("endsOn") || null,
              products: [
                ...f.getAll("products").map(Number),
                // Members beyond the products listed below have no checkbox; keep them.
                ...String(edit?.products ?? "")
                  .split(",")
                  .filter((member) => member && !products.data?.items.some((item) => String(item.id) === member))
                  .map(Number),
              ],
            });
            form.reset();
            setEdit(null);
          }, "Collection saved");
        }}
      >
        <h2>{edit ? "Edit collection" : "New collection"}</h2>
        {["name", "slug", "description", "banner"].map((k) => (
          <label key={k}>
            {k === "banner" ? "Banner image URL" : label(k)}
            {k === "description" ? (
              <textarea name={k} rows={3} defaultValue={String(edit?.[k] ?? "")} />
            ) : (
              <input
                name={k}
                required={k === "name" || k === "slug"}
                pattern={k === "slug" ? "[a-z0-9]+(-[a-z0-9]+)*" : undefined}
                title={k === "slug" ? "Lowercase letters and numbers, joined by hyphens" : undefined}
                placeholder={k === "banner" ? "https://… or /images/…" : undefined}
                defaultValue={String(edit?.[k] ?? "")}
              />
            )}
          </label>
        ))}
        <fieldset className="picker">
          <legend>Products in this collection</legend>
          {products.data?.items.map((item) => (
            <label key={item.id}>
              <input
                type="checkbox"
                name="products"
                value={item.id}
                defaultChecked={String(edit?.products ?? "")
                  .split(",")
                  .includes(String(item.id))}
              />{" "}
              {item.name}
            </label>
          ))}
        </fieldset>
        <label>
          <input type="checkbox" name="active" defaultChecked={edit ? !!edit.active : true} /> Published
        </label>
        <label>
          First published date
          <input type="date" name="startsOn" defaultValue={String(edit?.starts_on ?? "")} />
        </label>
        <label>
          Last published date
          <input type="date" name="endsOn" defaultValue={String(edit?.ends_on ?? "")} />
        </label>
        <label>
          <input type="checkbox" name="featured" defaultChecked={!!edit?.featured} /> Featured collection
        </label>
        <button disabled={action.busy}>Save collection</button>
        {edit && (
          <button type="button" onClick={() => setEdit(null)}>
            Cancel edit
          </button>
        )}
      </form>
      {rows.data?.map((r) => (
        <div className="admin-row" key={String(r.id)}>
          {r.name}
          <button onClick={() => setEdit(r)}>Edit</button>
          <button
            onClick={() => {
              if (confirm("Delete " + r.name + "?"))
                action.run(() => update("/admin/collections/" + r.id, "DELETE"), "Collection deleted");
            }}
          >
            Delete
          </button>
        </div>
      ))}
    </>
  );
}

function Editorial() {
  const rows = useApi<{ slug: string; title: string; body: string }[]>("/admin/content"),
    action = useAction();
  return (
    <>
      <p>Review legal and policy language with the business owner before publishing.</p>
      <Feedback error={rows.error || action.error} />
      {rows.data?.map((row) => (
        <details key={row.slug}>
          <summary>{row.title}</summary>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const f = new FormData(e.currentTarget),
                publish = (e.nativeEvent as SubmitEvent).submitter?.getAttribute("value") === "publish";
              action.run(
                () =>
                  update("/admin/content/" + row.slug, "PUT", {
                    title: f.get("title"),
                    body: f.get("body"),
                    publish,
                  }),
                publish ? "Page published" : "Draft saved",
              );
            }}
          >
            <label>
              Title
              <input required name="title" defaultValue={row.title} />
            </label>
            <label>
              Content
              <textarea required rows={8} name="body" defaultValue={row.body} />
            </label>
            <button value="draft">Save draft</button>
            <button value="publish">Publish page</button>
          </form>
        </details>
      ))}
      <StudioSettings />
    </>
  );
}

function PartialRefundForm({ id }: { id: string }) {
  const a = useAction(),
    [key, setKey] = useState(() => uuid());
  return (
    <details>
      <summary>Partial refund</summary>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            f = new FormData(form);
          a.run(async () => {
            await api(
              "/admin/orders/" + id + "/partial-refunds",
              "POST",
              { amount: f.get("amount"), reason: f.get("reason") },
              { "Idempotency-Key": key },
            );
            await client.invalidateQueries();
            form.reset();
            setKey(uuid());
          }, "Refund request recorded");
        }}
      >
        <label>
          Amount in INR
          <input type="number" name="amount" step=".01" min=".01" required />
        </label>
        <label>
          Reason
          <input name="reason" required />
        </label>
        <button disabled={a.busy}>Record request</button>
        <Feedback error={a.error} />
      </form>
    </details>
  );
}

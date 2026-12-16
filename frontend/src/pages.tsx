import { Preferences } from "./marketing";
import { StatusPage } from "./routes/guards";
import { useState } from "react";
import {
  Link,
  useNavigate,
  useParams,
  useLocation,
  NavLink,
  useSearchParams,
} from "react-router-dom";
import { useForm } from "react-hook-form";
import {
  ApiError,
  logoutSession,
  api,
  client,
  rupees,
  update,
  useApi,
  useStore,
  statusLabel,
  shortId,
} from "./api";
import { AddressFields, readAddress } from "./shop";
import { Heading, Feedback, useAction } from "./ui";
import type { Address, Auth, Order, Page } from "./types";
export function Access({
  mode,
  admin = false,
}: {
  mode: string;
  admin?: boolean;
}) {
  const { register, handleSubmit } = useForm<Record<string, string>>(),
    a = useAction(),
    nav = useNavigate(),
    [params] = useSearchParams(),
    setAuth = useStore((s) => s.setAuth);
  const reset = mode === "reset-password",
    forgot = mode === "forgot-password",
    signup = mode === "register";
  const title = reset
    ? "Reset your password"
    : forgot
      ? "Recover your account"
      : signup
        ? "Create an account"
        : admin
          ? "Administrator sign in"
          : "Welcome back";
  return (
    <section className="section narrow">
      <Heading>{title}</Heading>
      <form
        onSubmit={handleSubmit(async (v) =>
          a.run(
            async () => {
              if (forgot) {
                await api("/auth/forgot-password", "POST", { email: v.email });
                return;
              }
              if (reset) {
                await api("/auth/reset-password", "POST", {
                  token: params.get("token"),
                  password: v.password,
                });
                nav("/login");
                return;
              }
              const user = await api<Auth>("/auth/" + mode, "POST", v);
              if (admin && !user.roles.includes("ADMIN")) {
                await logoutSession();
                throw new Error(
                  "This account does not have administrative access.",
                );
              }
              if (!user.roles.includes("ADMIN")) {
                try {
                  await api(
                    "/cart/merge",
                    "POST",
                    undefined,
                    { Authorization: "Bearer " + user.accessToken },
                    false,
                  );
                } catch {
                  useStore
                    .getState()
                    .notify("Signed in. Your guest bag could not be merged.");
                }
              }
              client.clear();
              setAuth(user);
              const next = params.get("next") || "";
              nav(
                user.roles.includes("ADMIN")
                  ? "/admin/dashboard"
                  : /^\/(checkout|account(?:\/[a-z0-9-]+)*)$/i.test(next)
                    ? next
                    : "/account",
                { replace: true },
              );
            },
            forgot ? "If an account exists, check your email." : undefined,
          ),
        )}
      >
        {signup && (
          <label>
            Name
            <input required autoComplete="name" {...register("name")} />
          </label>
        )}
        {!reset && (
          <label>
            Email
            <input
              required
              type="email"
              autoComplete="email"
              {...register("email")}
            />
          </label>
        )}
        {!forgot && (
          <label>
            Password
            <input
              required
              type="password"
              minLength={signup || reset ? 10 : 1}
              maxLength={72}
              autoComplete={
                signup || reset ? "new-password" : "current-password"
              }
              {...register("password")}
            />
          </label>
        )}
        <Feedback error={a.error} />
        <button disabled={a.busy}>
          {forgot
            ? "Email reset link"
            : reset
              ? "Set new password"
              : signup
                ? "Register"
                : "Sign in"}
        </button>
      </form>
      {!admin && (
        <div className="inline">
          <Link className="under" to={signup ? "/login" : "/register"}>
            {signup ? "Sign in" : "Create account"}
          </Link>
          <Link className="under" to="/forgot-password">
            Forgot password?
          </Link>
        </div>
      )}
    </section>
  );
}
export function Account() {
  const tab = useLocation().pathname.split("/")[2] || "orders";
  const auth = useStore((s) => s.auth),
    setAuth = useStore((s) => s.setAuth),
    nav = useNavigate(),
    [page, setPage] = useState(0),
    orders = useApi<Page<Order>>(
      "/orders?page=" + page,
      !!auth && tab === "orders",
    ),
    reviews = useApi<
      {
        id: number;
        name: string;
        slug: string;
        rating: number;
        comment: string;
      }[]
    >("/account/reviews", !!auth && tab === "reviews"),
    addresses = useApi<Address[]>(
      "/account/addresses",
      !!auth && tab === "addresses",
    ),
    returns = useApi<{ order_id: string; status: string; reason: string }[]>(
      "/account/returns?page=" + page,
      !!auth && tab === "returns",
    ),
    profile = useApi<{ name: string }>("/account", !!auth),
    a = useAction();
  if (!auth) return <Access mode="login" />;
  return (
    <section className="section">
      <div className="section-head">
        <Heading>{profile.data?.name || auth.name}’s account</Heading>
        <button
          className="secondary"
          onClick={() =>
            a.run(async () => {
              await logoutSession();
              setAuth(null);
              client.clear();
              nav("/");
            })
          }
        >
          Sign out
        </button>
      </div>
      <nav aria-label="My account" className="account-nav">
        {[
          "orders",
          "preferences",
          "profile",
          "addresses",
          "security",
          "reviews",
          "returns",
        ].map((v) => (
          <NavLink key={v} to={"/account/" + v}>
            {v}
          </NavLink>
        ))}
      </nav>
      <Feedback
        error={
          orders.error ||
          addresses.error ||
          profile.error ||
          reviews.error ||
          returns.error ||
          a.error
        }
      />
      <div className="account-detail">
        {tab === "orders" && (
          <>
            <h2>Orders</h2>
            {orders.data?.total === 0 && <p>No orders yet.</p>}
            {orders.data?.items.map((o) => (
              <p key={o.id}>
                <Link className="under" to={"/account/orders/" + o.id}>
                  {shortId(o.id)} · {new Date(o.createdAt).toLocaleDateString("en-IN", { dateStyle: "medium" })} · {statusLabel(o.status)} · {rupees(o.total)}
                </Link>
              </p>
            ))}
            {(page > 0 || (orders.data?.total || 0) > 20) && (
              <div className="inline">
                <button disabled={!page} onClick={() => setPage(page - 1)}>
                  Previous orders
                </button>
                <button
                  disabled={(page + 1) * 20 >= (orders.data?.total || 0)}
                  onClick={() => setPage(page + 1)}
                >
                  More orders
                </button>
              </div>
            )}
          </>
        )}
        {tab === "reviews" && (
          <>
            <h2>Your reviews</h2>
            {reviews.data?.length ? (
              reviews.data.map((r) => (
                <div key={r.id}>
                  <Link to={"/products/" + r.slug}>
                    {r.name} · {r.rating}/5
                  </Link>
                  <p>{r.comment}</p>
                  <button
                    className="textbtn"
                    onClick={() =>
                      a.run(
                        () => update("/account/reviews/" + r.id, "DELETE"),
                        "Review removed",
                      )
                    }
                  >
                    Remove review
                  </button>
                </div>
              ))
            ) : (
              <p>No reviews yet.</p>
            )}
          </>
        )}
        {tab === "addresses" && (
          <>
            <h2>Address book</h2>
            {addresses.data?.map((ad) => (
              <p key={ad.id}>
                {ad.name}, {ad.line1}, {ad.city} {ad.pin}{" "}
                <button
                  className="textbtn"
                  onClick={() =>
                    a.run(() => update("/account/addresses/" + ad.id, "DELETE"))
                  }
                >
                  Remove
                </button>
              </p>
            ))}
            <details>
              <summary>Add address</summary>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  const f = new FormData(e.currentTarget);
                  a.run(
                    () => update("/account/addresses", "POST", readAddress(f)),
                    "Address saved",
                  );
                }}
              >
                <AddressFields />
                <button>Save address</button>
              </form>
            </details>
          </>
        )}
        {tab === "preferences" && <Preferences />}
        {tab === "profile" && (
          <>
            <h2>Profile</h2>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const name = new FormData(e.currentTarget).get(
                  "name",
                ) as string;
                a.run(async () => {
                  await update("/account", "PUT", { name });
                  setAuth({ ...auth, name });
                }, "Profile saved");
              }}
            >
              <label>
                Name
                <input name="name" defaultValue={auth.name} required />
              </label>
              <p>{auth.email}</p>
              <button>Save profile</button>
            </form>
          </>
        )}
        {tab === "security" && (
          <>
            <h2>Change password</h2>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const f = new FormData(e.currentTarget);
                a.run(async () => {
                  await api("/account/password", "POST", Object.fromEntries(f));
                  setAuth(null);
                  client.clear();
                  nav("/login");
                }, "Password changed");
              }}
            >
              {["currentPassword", "newPassword"].map((k, i) => (
                <label key={k}>
                  {i ? "New password" : "Current password"}
                  <input
                    type="password"
                    name={k}
                    minLength={i ? 10 : 1}
                    required
                  />
                </label>
              ))}
              <button>Change password</button>
            </form>
          </>
        )}
        {tab === "returns" && (
          <>
            <h2>Returns and refunds</h2>
            {returns.data?.length === 0 && (
              <p>
                No requests yet. You can request a refund from a delivered
                order.
              </p>
            )}
            {returns.data?.map((r) => (
              <p key={r.order_id}>
                <Link to={"/account/orders/" + r.order_id}>{r.order_id}</Link> ·{" "}
                {statusLabel(r.status)} · {r.reason}
              </p>
            ))}
            <button disabled={!page} onClick={() => setPage(page - 1)}>
              Previous
            </button>
            <button
              disabled={returns.data?.length !== 20}
              onClick={() => setPage(page + 1)}
            >
              Next
            </button>
          </>
        )}
      </div>
    </section>
  );
}
export function Info() {
  const { page = "about" } = useParams(),
    a = useAction();
  const aliases: Record<string, string> = {
    "shipping-policy": "shipping",
    "return-policy": "returns",
    "privacy-policy": "privacy",
    "terms-and-conditions": "terms",
  };
  const slug = aliases[page] || page;
  const studio = useApi<Record<string,string>>("/studio", page==="contact");
  const content = useApi<{ title: string; body: string }>(
    "/content/" + encodeURIComponent(slug),
    page !== "contact",
  );
  if (page === "contact")
    return (
      <section className="section narrow">
        <Heading>Contact the studio</Heading>
        <address>
          {studio.data?.contactEmail && <p><a href={"mailto:"+studio.data.contactEmail}>{studio.data.contactEmail}</a></p>}
          {studio.data?.contactPhone && <p><a href={"tel:"+studio.data.contactPhone}>{studio.data.contactPhone}</a></p>}
          {studio.data?.businessAddress}
        </address>
        <p>
          For order support, personalized candles, wedding favours and corporate
          gifts.
        </p>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const form = e.currentTarget,
              data = Object.fromEntries(new FormData(form));
            a.run(async () => {
              await api("/contact", "POST", data);
              form.reset();
            }, "Your message reached the studio");
          }}
        >
          <label>
            Name
            <input name="name" required />
          </label>
          <label>
            Email
            <input type="email" name="email" required />
          </label>
          <label>
            Inquiry type
            <select name="topic" defaultValue="GENERAL">
              <option value="GENERAL">General inquiry</option>
              <option value="WEDDING">Wedding gifts</option>
              <option value="CORPORATE">Corporate gifts</option>
              <option value="BULK">Bulk order</option>
              <option value="ORDER_SUPPORT">Order support</option>
            </select>
          </label>
          <label>
            Message
            <textarea name="message" required minLength={5} />
          </label>
          <button>Send message</button>
          <Feedback error={a.error} />
        </form>
      </section>
    );
  if (content.isLoading)
    return (
      <section className="section" role="status">
        Loading page…
      </section>
    );
  if (content.error instanceof ApiError && content.error.status === 404)
    return <StatusPage status={404} />;
  if (content.error)
    return (
      <section className="section">
        <Feedback error={content.error} />
      </section>
    );
  if (!content.data) return <StatusPage status={404} />;
  return (
    <section className="section narrow">
      <Heading>{content.data.title}</Heading>
      {content.data.body.split("\n\n").map((block, i) => (
        <p key={i} style={{ whiteSpace: "pre-line" }}>
          {block}
        </p>
      ))}
    </section>
  );
}

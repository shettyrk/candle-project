import { useEffect, useState } from "react";
import {
  Link,
  NavLink,
  Outlet,
  useLocation,
  useNavigate,
} from "react-router-dom";
import {
  Bell,
  ChevronRight,
  ExternalLink,
  Flame,
  Menu,
  Search,
  UserRound,
} from "lucide-react";
import { logoutSession, useApi, useStore } from "../api";
import { useAction, Feedback } from "../ui";
const groups = [
  ["Workspace", ["dashboard", "analytics", "reports"]],
  [
    "Commerce",
    [
      "orders",
      "products",
      "categories",
      "collections",
      "inventory",
      "payments",
      "refunds",
      "shipments",
    ],
  ],
  ["Customers", ["customers", "reviews", "coupons", "marketing", "newsletter"]],
  ["Store", ["content", "media", "notifications", "audit-logs", "settings"]],
] as const;
export function title(value: string) {
  return value.replaceAll("-", " ").replace(/^./, (v) => v.toUpperCase());
}
export function AdminLayout() {
  const loc = useLocation(),
    nav = useNavigate(),
    auth = useStore((s) => s.auth),
    notice = useStore((s) => s.message),
    notify = useStore((s) => s.notify),
    act = useAction();
  const [collapsed, setCollapsed] = useState(false),
    [mobile, setMobile] = useState(false),
    [panel, setPanel] = useState(""),
    [term, setTerm] = useState(""),
    [query, setQuery] = useState("");
  useEffect(() => {
    const id = setTimeout(() => setQuery(term.trim()), 250);
    return () => clearTimeout(id);
  }, [term]);
  const results = useApi<{ label: string; href: string }[]>(
      "/admin/search?q=" + encodeURIComponent(query),
      query.length > 1 && panel === "search",
    ),
    alerts = useApi<{ label: string; href: string }[]>(
      "/admin/activity",
      panel === "notifications",
    );
  const parts = loc.pathname.split("/").filter(Boolean).slice(1);
  useEffect(() => {
    setPanel("");
    setMobile(false);
    setTerm("");
    document.title =
      title(loc.pathname.split("/").pop() || "Dashboard") +
      " · Glow & Wick Admin";
  }, [loc.pathname]);
  useEffect(() => {
    if (notice) {
      const id = setTimeout(() => notify(""), 3500);
      return () => clearTimeout(id);
    }
  }, [notice, notify]);
  return (
    <div
      className={
        "admin-shell " +
        (collapsed ? " condensed" : "") +
        (mobile ? " drawer-open" : "")
      }
      onKeyDown={(e) => {
        if (e.key === "Escape") {
          setPanel("");
          setMobile(false);
        }
      }}
    >
      <a className="skip" href="#admin-main">
        Skip to workspace
      </a>
      <aside className="admin-sidebar">
        <Link className="admin-brand" to="/admin/dashboard">
          <Flame /> Glow &amp; Wick
        </Link>
        <small>STORE ADMINISTRATION</small>
        <nav aria-label="Administration">
          {groups.map(([name, links]) => (
            <section key={name}>
              <h2>{name}</h2>
              {links.map((k) => (
                <NavLink key={k} to={"/admin/" + k}>
                  {title(k)}
                </NavLink>
              ))}
            </section>
          ))}
        </nav>
      </aside>
      <div className="admin-work">
        <header className="admin-bar">
          <button
            className="icon"
            aria-label="Toggle sidebar"
            onClick={() =>
              window.matchMedia("(max-width:800px)").matches
                ? setMobile(!mobile)
                : setCollapsed(!collapsed)
            }
          >
            <Menu />
          </button>
          <div className="admin-search">
            <Search size={18} />
            <input
              aria-label="Search store administration"
              value={term}
              onFocus={() => setPanel("search")}
              onChange={(e) => {
                setTerm(e.target.value);
                setPanel("search");
              }}
              placeholder="Search products, orders, customers…"
            />
            {panel === "search" && query.length > 1 && (
              <div className="admin-pop">
                <Feedback error={results.error} />
                {results.data?.map((r) => (
                  <Link key={r.href} to={r.href}>
                    {r.label}
                  </Link>
                ))}
                {results.data?.length === 0 && <p>No matching records</p>}
              </div>
            )}
          </div>
          <a className="view-store" href="/" target="_blank" rel="noreferrer">
            View store <ExternalLink size={15} />
          </a>
          <div className="admin-control">
            <button
              className="icon"
              aria-label="Notifications"
              aria-expanded={panel === "notifications"}
              onClick={() =>
                setPanel(panel === "notifications" ? "" : "notifications")
              }
            >
              <Bell />
            </button>
            {panel === "notifications" && (
              <div className="admin-pop">
                <strong>Recent activity</strong>
                <Feedback error={alerts.error} />
                {alerts.data?.map((r, i) => (
                  <Link key={i} to={r.href}>
                    {r.label}
                  </Link>
                ))}
                <Link to="/admin/notifications">All notifications</Link>
              </div>
            )}
          </div>
          <div className="admin-control">
            <button
              aria-label="Administrator menu"
              className="icon"
              onClick={() => setPanel(panel === "profile" ? "" : "profile")}
            >
              <UserRound />
            </button>
            {panel === "profile" && (
              <div className="admin-pop">
                <strong>{auth?.name}</strong>
                <Link to="/admin/profile">Profile</Link>
                <Link to="/admin/settings/security">Session security</Link>
                <button
                  onClick={() =>
                    act.run(async () => {
                      await logoutSession();
                      nav("/admin/login", { replace: true });
                    })
                  }
                >
                  Log out
                </button>
              </div>
            )}
          </div>
        </header>
        <main id="admin-main">
          <nav className="crumb" aria-label="Breadcrumb">
            <Link to="/admin/dashboard">Admin</Link>
            {parts.map((x, i) => (
              <span key={i}>
                <ChevronRight size={14} />
                {/^[0-9a-f]{8}-[0-9a-f-]{27}$/i.test(x) ? "#" + x.slice(0, 8).toUpperCase() : title(x)}
              </span>
            ))}
          </nav>
          <Outlet />
        </main>
      </div>
      {notice && (
        <div role="status" className="toast">
          {notice}
        </div>
      )}
    </div>
  );
}

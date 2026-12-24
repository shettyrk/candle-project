import { useEffect, useState, type ReactNode } from "react";
import { Link, Navigate, Outlet, useLocation } from "react-router-dom";
import { initializeSession, useStore } from "../api";
import type { Auth } from "../types";
export function SessionBoundary({ children }: { children: ReactNode }) {
  const [phase, set] = useState("loading"),
    [attempt, retry] = useState(0);
  useEffect(() => {
    let live = true;
    initializeSession()
      .then(() => live && set("ready"))
      .catch(() => live && set("error"));
    return () => {
      live = false;
    };
  }, [attempt]);
  if (phase === "error")
    return (
      <main className="access-state">
        <h1>Session service unavailable</h1>
        <button
          onClick={() => {
            set("loading");
            retry(attempt + 1);
          }}
        >
          Retry
        </button>
      </main>
    );
  return phase === "ready" ? (
    children
  ) : (
    <main role="status" className="access-state">
      Restoring your session…
    </main>
  );
}
export function StatusPage({ status }: { status: 401 | 403 | 404 }) {
  return (
    <main className="access-state">
      <small>{status}</small>
      <h1>{status === 403 ? "Access denied" : status === 401 ? "Sign in required" : "Page not found"}</h1>
      <p>
        {status === 403
          ? "Your account does not have access to this area."
          : status === 404
            ? "Check the address or return to the store."
            : "Sign in to continue."}
      </p>
      <Link className="button" to={status === 401 ? "/login" : "/"}>
        {status === 401 ? "Sign in" : "Return to store"}
      </Link>
    </main>
  );
}
export function ProtectedRoute({ admin = false }: { admin?: boolean }) {
  const auth = useStore((s) => s.auth),
    loc = useLocation();
  return auth ? (
    <Outlet />
  ) : (
    <Navigate replace to={admin ? "/admin/login" : "/login?next=" + encodeURIComponent(loc.pathname)} />
  );
}
export function AdminRoute() {
  const auth = useStore((s) => s.auth);
  return !auth ? (
    <Navigate replace to="/admin/login" />
  ) : auth.roles.includes("ADMIN") ? (
    <Outlet />
  ) : (
    <StatusPage status={403} />
  );
}
export function CustomerRoute() {
  const auth = useStore((s) => s.auth);
  return auth?.roles.includes("ADMIN") ? <Navigate replace to="/admin/dashboard" /> : <ProtectedRoute />;
}
/** Where to go after signing in: the page in `?next=` when it is one of ours, otherwise the role's home. */
export function landingPage(auth: Auth, search: string) {
  if (auth.roles.includes("ADMIN")) return "/admin/dashboard";
  const next = new URLSearchParams(search).get("next") || "";
  return /^\/(checkout|account(?:\/[a-z0-9-]+)*)$/i.test(next) ? next : "/account";
}
export function RoleBasedRedirect() {
  const auth = useStore((s) => s.auth),
    { search } = useLocation();
  return <Navigate replace to={auth ? landingPage(auth, search) : "/login"} />;
}
export function GuestRoute({ admin = false }: { admin?: boolean }) {
  const auth = useStore((s) => s.auth);
  return !auth ? (
    <Outlet />
  ) : admin && !auth.roles.includes("ADMIN") ? (
    <StatusPage status={403} />
  ) : (
    <RoleBasedRedirect />
  );
}

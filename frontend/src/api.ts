import { create } from "zustand";
import { QueryClient, keepPreviousData, useQuery } from "@tanstack/react-query";
import type { Auth } from "./types";
const guestKey = "glow-guest",
  hint = "gw-session";
export const client = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 20000,
      // A 4xx answer will not change on a second try; retrying only delays the message.
      retry: (failures, error) => failures < 1 && !(error instanceof ApiError && error.status < 500),
    },
  },
});
export const useStore = create<{
  auth: Auth | null;
  setAuth: (value: Auth | null) => void;
  message: string;
  notify: (s: string) => void;
}>((set) => ({
  auth: null,
  message: "",
  setAuth: (auth) => {
    if (auth) localStorage.setItem(hint, "1");
    else localStorage.removeItem(hint);
    set({ auth });
  },
  notify: (message) => set({ message }),
}));
/**
 * Random v4 UUID. crypto.randomUUID only exists on HTTPS pages and localhost,
 * so fall back to crypto.getRandomValues, which works on plain HTTP too.
 */
export function uuid(): string {
  if (typeof crypto.randomUUID === "function") return crypto.randomUUID();
  const b = crypto.getRandomValues(new Uint8Array(16));
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const h = Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}
function guest() {
  let token = localStorage.getItem(guestKey);
  if (!token) {
    token = uuid();
    localStorage.setItem(guestKey, token);
  }
  return token;
}
let refreshing: Promise<void> | undefined;
export async function api<T>(
  path: string,
  method = "GET",
  body?: unknown,
  extra: Record<string, string> = {},
  retry = true,
): Promise<T> {
  const auth = useStore.getState().auth;
  const form = body instanceof FormData;
  const headers: Record<string, string> = {
    "X-Guest-Token": guest(),
    "X-Store-Client": "browser",
    ...extra,
  };
  if (body !== undefined && !form) headers["Content-Type"] = "application/json";
  if (
    auth &&
    ![
      "/auth/refresh",
      "/auth/login",
      "/auth/register",
      "/auth/logout",
      "/auth/forgot-password",
      "/auth/reset-password",
    ].includes(path)
  )
    headers.Authorization = "Bearer " + auth.accessToken;
  const res = await fetch("/api/v1" + path, {
    method,
    credentials: "same-origin",
    headers,
    body: body === undefined ? undefined : form ? (body as FormData) : JSON.stringify(body),
  });
  if (
    res.status === 401 &&
    auth &&
    retry &&
    !["/auth/login", "/auth/register", "/auth/refresh", "/auth/logout"].includes(path)
  ) {
    const current = useStore.getState().auth;
    if (current?.email !== auth.email) throw new Error("Your session changed. Please try again.");
    if (current.accessToken !== auth.accessToken) return api(path, method, body, extra, false);
    await renew();
    if (useStore.getState().auth?.email !== auth.email) throw new Error("Your session changed. Please try again.");
    return api(path, method, body, extra, false);
  }
  const bodyText = await res.text();
  let value;
  try {
    value = JSON.parse(bodyText);
  } catch {
    value = bodyText;
  }
  if (!res.ok)
    throw new ApiError(
      res.status,
      value?.detail || value?.message || value?.error || "Request failed (" + res.status + ")",
    );
  return value as T;
}
/** Set `keep` on searchable lists to leave the current rows on screen while the next ones load. */
export function useApi<T>(path: string, enabled = true, keep = false) {
  const auth = useStore((s) => s.auth);
  return useQuery({
    queryKey: [path, auth?.email ?? "guest"],
    queryFn: () => api<T>(path),
    enabled,
    placeholderData: keep ? keepPreviousData : undefined,
  });
}
/** Bag and wishlist writes change nothing else on screen, so only their own queries reload. */
const scopes = ["/cart", "/wishlist"];
export async function update<T>(path: string, method: string, body?: unknown) {
  const result = await api<T>(path, method, body);
  const scope = scopes.find((s) => path === s || path.startsWith(s + "/"));
  await client.invalidateQueries(
    scope ? { predicate: (query) => String(query.queryKey[0]).startsWith(scope) } : undefined,
  );
  return result;
}
export const rupees = (n: number | string | undefined) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 2,
    minimumFractionDigits: 0,
  }).format(Number(n || 0));

const statusNames: Record<string, string> = {
  PAYMENT_PENDING: "Awaiting payment",
  REFUND_INITIATED: "Refund in progress",
  ATTEMPT_FAILED: "Payment attempt failed",
  ACTIVE: "Published",
  PERCENT: "Percentage",
  FIXED: "Fixed amount",
};
/** Readable order, payment, refund or publication status: PAYMENT_PENDING → Awaiting payment. */
export function statusLabel(status: string | null | undefined) {
  if (!status) return "";
  if (statusNames[status]) return statusNames[status];
  const words = status.replace(/[_-]+/g, " ").toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}
export const shortId = (id: unknown) => "#" + String(id).slice(0, 8).toUpperCase();
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}
let epoch = 0;
async function refreshBrowser(legacy?: string) {
  const revision = epoch;
  const execute = async () => {
    if (revision !== epoch) return;
    const user = await api<Auth>("/auth/refresh", "POST", legacy ? { refreshToken: legacy } : undefined, {}, false);
    if (revision === epoch) useStore.getState().setAuth(user);
  };
  if (typeof navigator !== "undefined" && navigator.locks) await navigator.locks.request("gw-rotate", execute);
  else await execute();
}
function renew(legacy?: string) {
  refreshing ??= refreshBrowser(legacy)
    .catch((e) => {
      if (e instanceof ApiError && e.status === 401) {
        useStore.getState().setAuth(null);
        client.clear();
      }
      throw e;
    })
    .finally(() => {
      refreshing = undefined;
    });
  return refreshing;
}
let starting: Promise<void> | undefined;
export function initializeSession() {
  starting ??= (async () => {
    const old = sessionStorage.getItem("glow-auth");
    let legacy: string | undefined;
    if (old) {
      sessionStorage.removeItem("glow-auth");
      try {
        legacy = JSON.parse(old).refreshToken;
      } catch {
        /* stale storage */
      }
    }
    if (!legacy && !localStorage.getItem(hint)) return;
    try {
      await renew(legacy);
      const state = useStore.getState();
      if (!state.auth) return;
      const identity = await api<Partial<Auth>>("/auth/me");
      if (useStore.getState().auth) state.setAuth({ ...useStore.getState().auth!, ...identity });
    } catch (e) {
      if (!(e instanceof ApiError && e.status === 401)) {
        starting = undefined;
        throw e;
      }
    }
  })();
  return starting;
}
export async function logoutSession() {
  await api("/auth/logout", "POST");
  epoch++;
  useStore.getState().setAuth(null);
  client.clear();
}

export async function downloadDocument(path: string, filename: string) {
  const text = await api<string>(path);
  const url = URL.createObjectURL(new Blob([text], { type: "text/plain;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

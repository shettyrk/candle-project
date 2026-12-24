import assert from "node:assert/strict";
import { test, before, after } from "node:test";
import { build } from "esbuild";
import { writeFile, unlink } from "node:fs/promises";
import { JSDOM } from "jsdom";
import { MemoryRouter, Routes, Route } from "react-router-dom";
import React, { act } from "react";
import { createRoot } from "react-dom/client";
import { renderToStaticMarkup } from "react-dom/server";
const output = new URL("./.compiled-tests.mjs", import.meta.url);
let application;
before(async () => {
  const dom = new JSDOM('<div id="root"></div>', {
    url: "https://studio.example",
  });
  Object.assign(globalThis, {
    window: dom.window,
    document: dom.window.document,
    sessionStorage: dom.window.sessionStorage,
    localStorage: dom.window.localStorage,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  const built = await build({
    stdin: {
      contents:
        "export { Quantity } from './src/ui';export {Summary,FreeShippingNudge} from './src/shop';export {readAddress} from './src/address';export {addressSchema} from './src/validation';export {api,useStore,initializeSession} from './src/api';export {landingPage,AdminRoute,CustomerRoute,GuestRoute,RoleBasedRedirect} from './src/routes/guards'",
      resolveDir: process.cwd(),
    },
    bundle: true,
    packages: "external",
    jsx: "automatic",
    platform: "node",
    format: "esm",
    write: false,
  });
  await writeFile(output, built.outputFiles[0].text);
  application = await import(output);
});
after(async () => {
  await unlink(output);
  window.close();
});
test("quantity control prevents selecting more stock and emits decrements", async () => {
  const root = createRoot(document.getElementById("root"));
  let quantity;
  await act(() =>
    root.render(
      React.createElement(application.Quantity, {
        value: 2,
        max: 2,
        onChange: (value) => (quantity = value),
      }),
    ),
  );
  const [minus, plus] = document.querySelectorAll("button");
  assert.equal(plus.disabled, true);
  await act(() => minus.click());
  assert.equal(quantity, 1);
  await act(() => root.unmount());
});
test("validates shipping and independent billing fields", () => {
  const address = {
    name: "Anya",
    city: "Pune",
    state: "MH",
    pin: "411001",
    phone: "9999999999",
    line1: "1 Street",
    line2: "",
  };
  assert.equal(application.addressSchema.safeParse({ ...address, pin: "000000" }).success, false);
  assert.equal(application.addressSchema.safeParse({ ...address, phone: "123" }).success, false);
  const f = new FormData();
  for (const [k, v] of Object.entries(address)) f.set("bill-" + k, v);
  assert.deepEqual(application.readAddress(f, "bill-"), address);
});
test("an invalid address reports a readable message instead of validation JSON", () => {
  const f = new FormData();
  const address = { name: "A", phone: "9876543210", line1: "1 Road", city: "Pune", state: "MH", pin: "12" };
  for (const [k, v] of Object.entries(address)) {
    f.set(k, v);
    f.set("bill-" + k, v);
  }
  assert.throws(() => application.readAddress(f), { message: "Enter a six-digit PIN" });
  assert.throws(() => application.readAddress(f, "bill-"), { message: "Billing address: Enter a six-digit PIN" });
  f.set("pin", "411001");
  f.set("city", "  ");
  assert.throws(() => application.readAddress(f), { message: "Enter the city" });
});
test("checkout summary displays totals returned by server", () => {
  const html = renderToStaticMarkup(
    React.createElement(application.Summary, {
      q: { subtotal: 1200, discount: 100, shipping: 79, tax: 10, total: 1189 },
    }),
  );
  assert.match(html, /₹1,189/);
  assert.match(html, /−₹100/);
});
test("checkout summary hides empty discount and tax and shows free shipping", () => {
  const html = renderToStaticMarkup(
    React.createElement(application.Summary, {
      q: { subtotal: 1600, discount: 0, shipping: 0, tax: 0, total: 1600 },
    }),
  );
  assert.doesNotMatch(html, /discount/i);
  assert.doesNotMatch(html, /tax/i);
  assert.match(html, /Free/);
  assert.match(html, /₹1,600/);
});
test("free delivery progress uses subtotal minus discount like the server", () => {
  const nudge = (q, threshold) =>
    renderToStaticMarkup(React.createElement(application.FreeShippingNudge, { q, threshold }));
  assert.match(nudge({ subtotal: 1190, discount: 0 }, 1499), /Add <b>₹309<\/b> more/);
  assert.match(nudge({ subtotal: 1600, discount: 200 }, 1499), /Add <b>₹99<\/b> more/);
  assert.match(nudge({ subtotal: 1600, discount: 0 }, 1499), /qualifies for free standard delivery/);
  assert.equal(nudge({ subtotal: 1190 }, 0), "");
  assert.equal(nudge({}, 1499), "");
});
test("cart writes carry the same guest capability across requests", async () => {
  const requests = [];
  globalThis.fetch = async (path, options) => {
    requests.push({ path, ...options });
    return new Response("{}");
  };
  await application.api("/cart/items", "POST", { variantId: 7, quantity: 1 });
  await application.api("/cart/items/7", "PUT", { quantity: 2 });
  assert.equal(requests[0].headers["X-Guest-Token"], requests[1].headers["X-Guest-Token"]);
  assert.deepEqual(JSON.parse(requests[1].body), { quantity: 2 });
});
test("backend stock conflict is surfaced to caller", async () => {
  globalThis.fetch = async () => new Response('{"detail":"Sold out"}', { status: 409 });
  await assert.rejects(application.api("/cart/items", "POST", { variantId: 1, quantity: 9 }), /Sold out/);
});

const el = React.createElement;
async function guarded(guard, role, from) {
  application.useStore.getState().setAuth(role ? { roles: [role], role, email: "buyer@example.test" } : null);
  const root = createRoot(document.getElementById("root"));
  await act(() =>
    root.render(
      el(
        MemoryRouter,
        { initialEntries: [from] },
        el(
          Routes,
          null,
          el(Route, { element: el(guard) }, el(Route, { path: from, element: el("p", null, "Allowed route") })),
          ...["/admin/login", "/admin/dashboard", "/account", "/login"]
            .filter((v) => v !== from)
            .map((path) => el(Route, { key: path, path, element: el("p", null, path) })),
        ),
      ),
    ),
  );
  const visible = document.getElementById("root").textContent;
  await act(() => root.unmount());
  return visible;
}
test("admin guard redirects anonymous users and renders forbidden for customers", async () => {
  assert.equal(await guarded(application.AdminRoute, null, "/admin/products"), "/admin/login");
  assert.match(await guarded(application.AdminRoute, "CUSTOMER", "/admin/products"), /Access denied/);
  assert.equal(await guarded(application.AdminRoute, "ADMIN", "/admin/products"), "Allowed route");
});
test("guest login redirects a signed-in administrator and customer to their respective portals", async () => {
  assert.equal(await guarded(application.GuestRoute, "ADMIN", "/login"), "/admin/dashboard");
  assert.equal(await guarded(application.GuestRoute, "CUSTOMER", "/login"), "/account");
});
test("signing in returns to the requested page but never to an outside address", () => {
  const customer = { roles: ["CUSTOMER"] };
  assert.equal(application.landingPage(customer, "?next=/checkout"), "/checkout");
  assert.equal(application.landingPage(customer, "?next=//evil.example"), "/account");
  assert.equal(application.landingPage({ roles: ["ADMIN"] }, "?next=/checkout"), "/admin/dashboard");
});
test("reload rotates the cookie and reads identity from the authenticated endpoint", async () => {
  localStorage.setItem("gw-session", "1");
  const calls = [];
  globalThis.fetch = async (path, options) => {
    calls.push([path, options]);
    return Response.json(
      path.endsWith("refresh")
        ? { accessToken: "renewed", email: "studio@example.test" }
        : { roles: ["ADMIN"], role: "ADMIN", email: "studio@example.test" },
    );
  };
  await application.initializeSession();
  assert.deepEqual(
    calls.map((c) => c[0]),
    ["/api/v1/auth/refresh", "/api/v1/auth/me"],
  );
  assert.equal(calls[1][1].headers.Authorization, "Bearer renewed");
  assert.deepEqual(application.useStore.getState().auth.roles, ["ADMIN"]);
  assert.equal(localStorage.getItem("gw-session"), "1");
  assert.equal(sessionStorage.getItem("glow-auth"), null);
});

// @vitest-environment jsdom
import React from "react";
import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter, Routes, Route } from "react-router-dom";
import { QueryClientProvider } from "@tanstack/react-query";
import { AdminRoute } from "../src/routes/guards";
import { AdminLayout } from "../src/layouts/AdminLayout";
import { client, useStore } from "../src/api";
import type { Auth } from "../src/types";

afterEach(() => {
  cleanup();
  useStore.getState().setAuth(null);
  client.clear();
});
describe("admin deep links", () => {
  it.each(["ADMIN", "CUSTOMER"])(
    "checks the initialized %s identity before rendering the workspace",
    (role) => {
      useStore
        .getState()
        .setAuth({
          id: 1,
          name: "Store user",
          firstName: "Store",
          lastName: "user",
          email: "user@example.test",
          roles: [role],
          role,
          accountStatus: "ACTIVE",
          accessToken: "test",
          expiresIn: 900,
        } satisfies Auth);
      render(
        <QueryClientProvider client={client}>
          <MemoryRouter initialEntries={["/admin/products"]}>
            <Routes>
              <Route element={<AdminRoute />}>
                <Route path="/admin" element={<AdminLayout />}>
                  <Route
                    path="products"
                    element={<h1>Product management</h1>}
                  />
                </Route>
              </Route>
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>,
      );
      expect(
        screen.getByRole("heading", {
          name: role === "ADMIN" ? "Product management" : "Access denied",
        }),
      ).toBeTruthy();
      expect(
        !!screen.queryByRole("navigation", { name: "Administration" }),
      ).toBe(role === "ADMIN");
      expect(screen.queryByRole("link", { name: "Shopping bag" })).toBeNull();
    },
  );
});

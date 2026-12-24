import { Component, useEffect, useState, type ReactNode } from "react";
import { Heart, Plus, Star, Minus } from "lucide-react";
import { Link, useNavigate } from "react-router-dom";
import { rupees, update, useApi, useStore } from "./api";
import type { Page, Product, Id } from "./types";
export function useAction() {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    notify = useStore((s) => s.notify);
  return {
    busy,
    error,
    run: async (fn: () => Promise<unknown>, message?: string) => {
      if (busy) return;
      setBusy(true);
      setError("");
      try {
        await fn();
        if (message) notify(message);
      } catch (e) {
        const text = e instanceof Error ? e.message : "Please try again.";
        setError(text);
        notify(text);
      } finally {
        setBusy(false);
      }
    },
  };
}
/** The value once it has stopped changing for `ms`, for search boxes that query the server. */
export function useDebounced<T>(value: T, ms = 250) {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const id = setTimeout(() => setSettled(value), ms);
    return () => clearTimeout(id);
  }, [value, ms]);
  return settled;
}
/**
 * Shows a message when a page crashes or its code cannot be downloaded (for example after a release
 * replaced the files) instead of a blank screen. Moving to another page clears it.
 */
export class ErrorBoundary extends Component<{ children: ReactNode; page?: string }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() {
    return { failed: true };
  }
  componentDidUpdate(previous: { page?: string }) {
    if (this.state.failed && previous.page !== this.props.page) this.setState({ failed: false });
  }
  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <section className="access-state" role="alert">
        <h1>This page could not be loaded</h1>
        <p>Reload to try again. Your bag is saved.</p>
        <button onClick={() => window.location.reload()}>Reload</button>
      </section>
    );
  }
}
export function Feedback({ error }: { error: unknown }) {
  return error ? (
    <p role="alert" className="error">
      {error instanceof Error ? error.message : String(error)}
    </p>
  ) : null;
}
export function Skeleton() {
  return (
    <div className="product-grid" aria-label="Loading candles" role="status">
      {[1, 2, 3, 4].map((i) => (
        <div key={i} className="loading" />
      ))}
    </div>
  );
}
export function Empty({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="empty">
      <h2>{title}</h2>
      {children}
    </div>
  );
}
export function HeartButton({ id }: { id: Id }) {
  const list = useApi<Page<Product>>("/wishlist"),
    active = list.data?.items.some((p) => p.id === id),
    action = useAction();
  return (
    <button
      type="button"
      className={"heart icon " + (active ? "saved" : "")}
      aria-pressed={!!active}
      aria-label={active ? "Remove from wishlist" : "Save to wishlist"}
      disabled={action.busy}
      onClick={() =>
        action.run(
          () => (active ? update("/wishlist/" + id, "DELETE") : update("/wishlist", "POST", { productId: id })),
          active ? "Removed from wishlist" : "Saved to wishlist",
        )
      }
    >
      <Heart size={17} fill={active ? "currentColor" : "none"} />
    </button>
  );
}
export function Card({ p }: { p: Product }) {
  const nav = useNavigate();
  const action = useAction(),
    variant = p.variants?.find((v) => v.stock > 0);
  return (
    <article className="product-card">
      <div className="card-photo">
        <Link to={"/products/" + p.slug}>
          <img loading="lazy" src={p.image || p.images?.[0]} alt={p.name} />
        </Link>
        <HeartButton id={p.id} />
      </div>
      <div className="product-meta">
        <span>{p.fragrance || p.category}</span>
        {p.rating > 0 && (
          <span className="inline">
            <Star size={12} fill="currentColor" />
            {Number(p.rating).toFixed(1)}
          </span>
        )}
      </div>
      <Link to={"/products/" + p.slug}>
        <h3>{p.name}</h3>
      </Link>
      <div className="card-bottom">
        <span>
          {rupees(p.price)} {p.comparePrice && p.comparePrice > p.price ? <del>{rupees(p.comparePrice)}</del> : null}
        </span>
        <button
          className="circle"
          disabled={!variant || action.busy}
          aria-label={p.customizable ? "Personalize " + p.name : "Add " + p.name + " to bag"}
          onClick={() =>
            p.customizable
              ? nav("/products/" + p.slug)
              : variant &&
                action.run(
                  () =>
                    update("/cart/items", "POST", {
                      variantId: variant.id,
                      quantity: 1,
                    }),
                  "Added to your bag",
                )
          }
        >
          <Plus size={15} />
        </button>
      </div>
      {!variant && <small>Sold out</small>}
    </article>
  );
}
export function Quantity({
  value,
  max,
  onChange,
  disabled = false,
}: {
  value: number;
  max: number;
  onChange: (v: number) => void;
  disabled?: boolean;
}) {
  return (
    <div className="quantity">
      <button
        type="button"
        aria-label="Decrease quantity"
        disabled={disabled || value <= 1}
        onClick={() => onChange(value - 1)}
      >
        <Minus size={14} />
      </button>
      <span aria-live="polite">{value}</span>
      <button
        type="button"
        aria-label="Increase quantity"
        disabled={disabled || value >= max}
        onClick={() => onChange(value + 1)}
      >
        <Plus size={14} />
      </button>
    </div>
  );
}
export function Heading({ children, over }: { children: ReactNode; over?: string }) {
  return (
    <header className="page-heading">
      {over && <p className="eyebrow">{over}</p>}
      <h1>{children}</h1>
    </header>
  );
}

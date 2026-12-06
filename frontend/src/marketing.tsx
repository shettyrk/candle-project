import { useState } from "react";
import { useParams } from "react-router-dom";
import { api, update, useApi } from "./api";
import { Feedback, useAction } from "./ui";

export function SubscriptionLink() {
  const { action } = useParams(),
    token = window.location.hash.slice(1),
    operation = useAction(),
    [done, setDone] = useState(false);
  if (!["confirm", "unsubscribe"].includes(action || "") || !token)
    return (
      <section className="section narrow">
        <h1>Subscription link unavailable</h1>
      </section>
    );
  const confirming = action === "confirm";
  return (
    <section className="section narrow">
      <h1>{confirming ? "Confirm subscription" : "Unsubscribe"}</h1>
      {done ? (
        <p>
          {confirming
            ? "Your subscription is confirmed."
            : "Your subscription has been removed."}
        </p>
      ) : (
        <button
          disabled={operation.busy}
          onClick={() =>
            operation.run(async () => {
              await api("/newsletter/" + action, "POST", { token });
              setDone(true);
            })
          }
        >
          {confirming ? "Confirm subscription" : "Unsubscribe from emails"}
        </button>
      )}
      <Feedback error={operation.error} />
    </section>
  );
}
export function Preferences() {
  const state = useApi<{
      subscribed: boolean;
      confirmed: boolean;
      reminders: boolean;
    }>("/account/preferences"),
    operation = useAction();
  if (!state.data) return <Feedback error={state.error} />;
  return (
    <form
      key={JSON.stringify(state.data)}
      onSubmit={(e) => {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        operation.run(
          () =>
            update("/account/preferences", "PUT", {
              subscribe: f.has("subscribe"),
              reminders: f.has("reminders"),
            }),
          "Preferences saved",
        );
      }}
    >
      <h2>Communication preferences</h2>
      <label>
        <input
          type="checkbox"
          name="subscribe"
          defaultChecked={state.data.subscribed}
        />{" "}
        Studio newsletter and offers
      </label>
      <label>
        <input
          type="checkbox"
          name="reminders"
          defaultChecked={state.data.reminders}
        />{" "}
        Email me about candles left in my bag
      </label>
      <p>
        {state.data.confirmed
          ? "Subscription confirmed"
          : state.data.subscribed
            ? "Email confirmation pending"
            : "Unsubscribed"}
      </p>
      <button disabled={operation.busy}>Save preferences</button>
      <Feedback error={operation.error} />
    </form>
  );
}
interface Campaign {
  id: number;
  name: string;
  subject: string;
  body: string;
  send_at: string;
  active: boolean;
  queued_at: string | null;
  recipients: number;
  sent: number;
}
export function Campaigns() {
  const [page, setPage] = useState(0),
    [edit, setEdit] = useState<Campaign | null>(null),
    state = useApi<{ items: Campaign[]; mailEnabled: boolean }>(
      "/admin/campaigns?page=" + page,
    ),
    op = useAction();
  const date = edit ? new Date(edit.send_at) : null;
  return (
    <>
      <h2>Promotional campaigns</h2>
      {state.data && !state.data.mailEnabled && (
        <p>Marketing email delivery is disabled in this environment.</p>
      )}
      <form
        key={edit?.id || "new"}
        onSubmit={(e) => {
          e.preventDefault();
          const form = e.currentTarget,
            f = new FormData(form);
          op.run(async () => {
            await update(
              "/admin/campaigns" + (edit ? "/" + edit.id : ""),
              edit ? "PUT" : "POST",
              {
                name: f.get("name"),
                subject: f.get("subject"),
                body: f.get("body"),
                sendAt: new Date(String(f.get("sendAt"))).toISOString(),
                active: f.has("active"),
              },
            );
            form.reset();
            setEdit(null);
          }, "Campaign saved");
        }}
      >
        <label>
          Campaign name
          <input
            name="name"
            maxLength={120}
            defaultValue={edit?.name}
            required
          />
        </label>
        <label>
          Email subject
          <input
            name="subject"
            maxLength={180}
            defaultValue={edit?.subject}
            required
          />
        </label>
        <label>
          Email body
          <textarea
            name="body"
            maxLength={12000}
            defaultValue={edit?.body}
            required
          />
        </label>
        <label>
          Scheduled local time
          <input
            type="datetime-local"
            name="sendAt"
            required
            defaultValue={
              date
                ? new Date(date.getTime() - date.getTimezoneOffset() * 60000)
                    .toISOString()
                    .slice(0, 16)
                : undefined
            }
          />
        </label>
        <label>
          <input type="checkbox" name="active" defaultChecked={edit?.active} />{" "}
          Enable scheduled delivery
        </label>
        <button disabled={op.busy}>Save campaign</button>
        {edit && (
          <button type="button" onClick={() => setEdit(null)}>
            Cancel edit
          </button>
        )}
      </form>
      <Feedback error={op.error || state.error} />
      {state.data?.items.map((c) => (
        <div key={c.id} className="admin-row">
          <strong>{c.name}</strong>
          {c.sent}/{c.recipients} sent
          {!c.queued_at && (
            <button onClick={() => setEdit(c)}>Edit campaign</button>
          )}
        </div>
      ))}
      {(page > 0 || state.data?.items.length === 50) && (
        <>
          <button disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </button>
          <button
            disabled={state.data?.items.length !== 50}
            onClick={() => setPage(page + 1)}
          >
            Next
          </button>
        </>
      )}
    </>
  );
}

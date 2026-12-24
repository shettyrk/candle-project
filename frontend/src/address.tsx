import type { Address } from "./types";
import { addressSchema } from "./validation";
type AddressInput = {
  label: string;
  autoComplete: string;
  type?: string;
  inputMode?: "tel" | "numeric";
  maxLength?: number;
  wide?: boolean;
};
/** Label, browser autofill token and phone-keyboard hint for each address field. */
const addressInputs: Record<
  keyof Address & ("name" | "phone" | "line1" | "line2" | "city" | "state" | "pin"),
  AddressInput
> = {
  name: { label: "Full name", autoComplete: "name" },
  phone: { label: "Phone", autoComplete: "tel", type: "tel", inputMode: "tel" },
  line1: { label: "Address line 1", autoComplete: "address-line1", wide: true },
  line2: { label: "Address line 2", autoComplete: "address-line2", wide: true },
  city: { label: "City", autoComplete: "address-level2" },
  state: { label: "State", autoComplete: "address-level1" },
  pin: { label: "PIN code", autoComplete: "postal-code", inputMode: "numeric", maxLength: 6 },
};
export function AddressFields({ prefix = "", defaults }: { prefix?: string; defaults?: Address }) {
  const section = prefix ? "billing " : "shipping ";
  return (
    <div className="fields address-fields">
      {(Object.keys(addressInputs) as (keyof typeof addressInputs)[]).map((k) => {
        const field = addressInputs[k];
        return (
          <label key={k} className={field.wide ? "wide" : undefined}>
            {field.label}
            <input
              required={k !== "line2"}
              name={prefix + k}
              defaultValue={defaults?.[k]}
              maxLength={field.maxLength ?? 200}
              type={field.type}
              inputMode={field.inputMode}
              autoComplete={section + field.autoComplete}
            />
          </label>
        );
      })}
    </div>
  );
}
export function readAddress(f: FormData, prefix = "") {
  const result = addressSchema.safeParse(
    Object.fromEntries(
      ["name", "phone", "line1", "line2", "city", "state", "pin"].map((k) => [k, String(f.get(prefix + k) || "")]),
    ),
  );
  // A ZodError's own message is a JSON dump, so show the first field message instead.
  if (!result.success)
    throw new Error((prefix ? "Billing address: " : "") + (result.error.issues[0]?.message || "Check the address"));
  return result.data;
}

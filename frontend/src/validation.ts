import { z } from "zod";
export const addressSchema = z.object({
  name: z.string().trim().min(1, "Enter the full name"),
  line1: z.string().trim().min(1, "Enter address line 1"),
  line2: z.string().optional(),
  city: z.string().trim().min(1, "Enter the city"),
  state: z.string().trim().min(1, "Enter the state"),
  pin: z.string().regex(/^[1-9][0-9]{5}$/, "Enter a six-digit PIN"),
  phone: z.string().regex(/^(?:\+91[ -]?)?[6-9][0-9]{9}$/, "Enter an Indian mobile number"),
});

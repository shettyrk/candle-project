export type Id = string | number;
export interface Variant {
  sku?: string;
  size?: string;
  weight?: string;
  originalPrice?: number;
  costPrice?: number;
  lowStockThreshold?: number;
  image?: string;
  id: Id;
  name: string;
  price: number;
  stock: number;
}
export interface Product {
  specifications?: Record<string, string>;
  altText?: string[];
  status?: string;
  customizable?: boolean;
  id: Id;
  slug: string;
  name: string;
  description: string;
  category: string;
  categoryId: Id;
  fragrance: string;
  waxType: string;
  price: number;
  comparePrice?: number;
  image: string;
  images: string[];
  variants: Variant[];
  stock: number;
  rating: number;
  burnTime: string;
  weight: string;
  dimensions: string;
  featured?: boolean;
  seoTitle?: string;
  seoDescription?: string;
}
export interface Page<T> {
  items: T[];
  total: number;
}
export interface Category {
  description?: string;
  image?: string;
  display_order?: number;
  active?: boolean;
  id: Id;
  slug: string;
  name: string;
}
export interface Line {
  lineId: Id;
  inscription?: string;
  variantId: Id;
  productId: Id;
  slug: string;
  name: string;
  variantName: string;
  image: string;
  quantity: number;
  price: number;
  stock: number;
}
export interface Totals {
  giftWrapFee?: number;
  subtotal: number;
  shipping: number;
  tax: number;
  discount: number;
  total: number;
  currency: string;
}
export interface Cart extends Partial<Totals> {
  items: Line[];
}
export interface Auth {
  accessToken: string;
  id: number;
  roles: string[];
  firstName: string;
  lastName: string;
  accountStatus: string;
  expiresIn: number;
  role: string;
  name: string;
  email: string;
}
export interface Address {
  id?: Id;
  name: string;
  line1: string;
  line2?: string;
  city: string;
  state: string;
  pin: string;
  phone: string;
}
export interface Order {
  subtotal?: number;
  discount?: number;
  shipping?: number;
  tax?: number;
  allowedTransitions?: string[];
  supportNotes?: { body: string; author: string; created_at: string }[];

  giftWrap?: boolean;
  giftWrapFee?: number;
  giftMessage?: string;
  shippingAddress?: Address;
  billingAddress?: Address;
  paymentStatus?: string;
  orderStatus?: string;
  financialStatus?: string;
  fulfillmentStatus?: string;
  trackingUrl?: string;
  partialRefunds?: {
    id: string;
    amount: number;
    reason: string;
    status: string;
  }[];
  refundStatus?: string;
  timeline?: { status: string; created_at: string }[];
  id: Id;
  status: string;
  email: string;
  paymentMethod: string;
  createdAt: string;
  total: number;
  items?: {
    inscription?: string;
    name: string;
    variantName: string;
    quantity: number;
    price: number;
  }[];
  trackingNumber?: string;
  carrier?: string;
}
export interface Options {
  giftWrapFee?: number;
  onlineAvailable?: boolean;
  codEnabled: boolean;
  onlineEnabled: boolean;
  freeShippingThreshold: number;
  standardFee: number;
  expressFee: number;
  taxRate: number;
}
export interface Review {
  title?: string;
  verifiedPurchase?: boolean;
  own?: boolean;
  id: Id;
  name?: string;
  rating: number;
  comment: string;
}

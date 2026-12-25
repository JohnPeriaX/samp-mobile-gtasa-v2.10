import type {Lang, Localized} from "./encodingFont";

export type AccentId =
  | "lavender" | "gold" | "champagne" | "silver" | "cyan" | "blue"
  | "green" | "amber" | "crimson" | "pink" | "royal" | "titanium";

export const ACCENTS: {id: AccentId; name: Localized}[] = [
  {id: "gold", name: {en: "Classic Gold", th: "ทองคลาสสิก", zh: "经典金"}},
  {id: "champagne", name: {en: "Champagne", th: "แชมเปญ", zh: "香槟金"}},
  {id: "silver", name: {en: "Glacier Silver", th: "เงินน้ำแข็ง", zh: "冰川银"}},
  {id: "cyan", name: {en: "Aurora Cyan", th: "ออโรร่าซียอน", zh: "极光青"}},
  {id: "blue", name: {en: "Ice Blue", th: "น้ำเงินคริสตัล", zh: "冰晶蓝"}},
  {id: "green", name: {en: "Emerald", th: "มรกต", zh: "翡翠绿"}},
  {id: "amber", name: {en: "Amber", th: "อำพัน", zh: "琥珀橙"}},
  {id: "crimson", name: {en: "Crimson", th: "คริมสัน", zh: "绯红"}},
  {id: "pink", name: {en: "Sakura Pink", th: "ซากุระ", zh: "樱花粉"}},
  {id: "lavender", name: {en: "Lavender", th: "ลาเวนเดอร์", zh: "薰衣草"}},
  {id: "royal", name: {en: "Royal Blue", th: "รอยัลบลู", zh: "皇家蓝"}},
  {id: "titanium", name: {en: "Titanium", th: "ไทเทเนียม", zh: "钛空灰"}},
];

export const DEFAULT_ACCENT: AccentId = "gold";

export function isAccentId(value: unknown): value is AccentId {
  return typeof value === "string" && ACCENTS.some(a => a.id === value);
}

export function accentName(id: AccentId, lang: Lang): string {
  const found = ACCENTS.find(a => a.id === id);
  if (!found) return id;
  return lang === "th" ? found.name.th : lang === "zh" ? found.name.zh : found.name.en;
}

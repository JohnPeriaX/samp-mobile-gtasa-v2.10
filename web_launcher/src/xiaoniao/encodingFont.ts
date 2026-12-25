/* Server encoding → in-game font mapping shared by the launcher settings UI.
   Mirrors EncodingFontPolicy.java and settings_contract::fontFamilyForCharset so the
   three layers agree on which font a selected server encoding uses. */

export type Lang = "en" | "th" | "zh";
export type EncodingId = "GBK" | "UTF-8" | "BIG5" | "CP1251" | "CP874" | "TIS-620";
export type FontId = "chinese" | "chinese_traditional" | "thai" | "arial_bold" | "custom";
export type Localized = {en: string; th: string; zh: string};

export type EncodingProfile = {
  id: EncodingId;
  script: Localized;
  font: Exclude<FontId, "custom">;
  sample: string;
  sampleLang: string;
};

export const ENCODING_PROFILES: Record<EncodingId, EncodingProfile> = {
  "GBK": {
    id: "GBK",
    script: {en: "Simplified Chinese", th: "จีนตัวย่อ", zh: "简体中文"},
    font: "chinese",
    sample: "你好，欢迎来到圣安地列斯",
    sampleLang: "zh-CN",
  },
  "UTF-8": {
    id: "UTF-8",
    script: {en: "International", th: "นานาชาติ", zh: "国际通用"},
    font: "arial_bold",
    sample: "Hello · สวัสดี · 你好 · Привет",
    sampleLang: "th",
  },
  "BIG5": {
    id: "BIG5",
    script: {en: "Traditional Chinese", th: "จีนตัวเต็ม", zh: "繁體中文"},
    font: "chinese_traditional",
    sample: "你好，歡迎來到聖安地列斯",
    sampleLang: "zh-TW",
  },
  "CP1251": {
    id: "CP1251",
    script: {en: "Cyrillic", th: "ซีริลลิก", zh: "西里尔文"},
    font: "arial_bold",
    sample: "Привет, добро пожаловать в Сан-Андреас",
    sampleLang: "ru",
  },
  "CP874": {
    id: "CP874",
    script: {en: "Thai (Windows-874)", th: "ไทย (Windows-874)", zh: "泰文 (Windows-874)"},
    font: "thai",
    sample: "สวัสดี ยินดีต้อนรับสู่ซานอันเดรียส",
    sampleLang: "th",
  },
  "TIS-620": {
    id: "TIS-620",
    script: {en: "Thai (TIS-620)", th: "ไทย (TIS-620)", zh: "泰文 (TIS-620)"},
    font: "thai",
    sample: "สวัสดี ยินดีต้อนรับสู่ซานอันเดรียส",
    sampleLang: "th",
  },
};

export const FONT_NAMES: Record<FontId, Localized> = {
  chinese: {en: "Simplified Chinese", th: "จีนตัวย่อ", zh: "简体中文"},
  chinese_traditional: {en: "Traditional Chinese", th: "จีนตัวเต็ม", zh: "繁體中文"},
  thai: {en: "Thai", th: "ไทย", zh: "泰文"},
  arial_bold: {en: "Latin & Cyrillic", th: "ละตินและซีริลลิก", zh: "拉丁与西里尔"},
  custom: {en: "Custom font", th: "ฟอนต์กำหนดเอง", zh: "自定义字体"},
};

export function normalizeEncoding(value: unknown): EncodingId {
  const raw = typeof value === "string" ? value.trim().toUpperCase() : "";
  switch (raw) {
    case "GB2312": return "GBK";
    case "UTF8": return "UTF-8";
    case "BIG-5": return "BIG5";
    case "WINDOWS-1251": return "CP1251";
    case "WINDOWS-874": return "CP874";
    case "TIS620": return "TIS-620";
    default: return raw in ENCODING_PROFILES ? raw as EncodingId : "GBK";
  }
}

export function isCustomFont(fontFamily: unknown): boolean {
  return typeof fontFamily === "string" && fontFamily.trim().toLowerCase() === "custom";
}

/** Font family the game uses for the selected encoding (custom fonts stay custom). */
export function fontForEncoding(value: unknown): Exclude<FontId, "custom"> {
  return ENCODING_PROFILES[normalizeEncoding(value)].font;
}

export function effectiveFont(encoding: unknown, fontFamily: unknown): FontId {
  return isCustomFont(fontFamily) ? "custom" : fontForEncoding(encoding);
}

/** Next stored font_family after the user picks a different encoding in Settings. */
export function fontAfterEncodingChange(currentFont: unknown, nextEncoding: unknown): FontId {
  return isCustomFont(currentFont) ? "custom" : fontForEncoding(nextEncoding);
}

export function encodingProfile(value: unknown): EncodingProfile {
  return ENCODING_PROFILES[normalizeEncoding(value)];
}

export function localized(text: Localized, lang: Lang): string {
  return lang === "th" ? text.th : lang === "zh" ? text.zh : text.en;
}

export function fontName(font: FontId, lang: Lang): string {
  return localized(FONT_NAMES[font] ?? FONT_NAMES.chinese, lang);
}

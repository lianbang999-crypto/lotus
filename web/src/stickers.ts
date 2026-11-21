// The stickers, as the app's `StickerArt` (ui/components/StickerSet.kt): a placed sticker stores its key, so keys never
// change. The pictures are the app's own (res/drawable-nodpi/sticker_*.png), copied in by web/build.mjs; the list is
// held to the Kotlin one by web/test/rows.test.ts.

export type StickerArt = { key: string; pack: "default" | "bliss"; label: string };

export const STICKER_PACKS: { key: "default" | "bliss"; label: string }[] = [
  { key: "default", label: "預設" },
  { key: "bliss", label: "極樂世界" },
];

export const STICKERS: StickerArt[] = [
  { key: "mala", pack: "default", label: "念佛圓滿" },
  { key: "sunrise", pack: "default", label: "早課" },
  { key: "moon", pack: "default", label: "晚課" },
  { key: "sutra", pack: "default", label: "讀經" },
  { key: "fish", pack: "default", label: "放生" },
  { key: "meal", pack: "default", label: "素食" },
  { key: "lotus", pack: "default", label: "法會" },
  { key: "heart", pack: "default", label: "感恩" },
  { key: "home", pack: "default", label: "家人" },
  { key: "tea", pack: "default", label: "喝茶" },
  { key: "walk", pack: "default", label: "散步" },
  { key: "bike", pack: "default", label: "騎車" },
  { key: "cake", pack: "default", label: "生日" },
  { key: "gift", pack: "default", label: "禮物" },
  { key: "notebook", pack: "default", label: "學習" },
  { key: "basket", pack: "default", label: "買菜" },
  { key: "travel", pack: "default", label: "旅行" },
  { key: "medicine", pack: "default", label: "吃藥" },
  { key: "plant", pack: "default", label: "澆花" },
  { key: "sleep", pack: "default", label: "好眠" },
  { key: "sun", pack: "default", label: "晴" },
  { key: "rain", pack: "default", label: "雨" },
  { key: "joy", pack: "default", label: "歡喜" },
  { key: "calm", pack: "default", label: "平靜" },
  { key: "bliss_mala", pack: "bliss", label: "念佛" },
  { key: "bliss_flowers", pack: "bliss", label: "盛花" },
  { key: "bliss_meal", pack: "bliss", label: "飯食" },
  { key: "bliss_walk", pack: "bliss", label: "經行" },
  { key: "bliss_water", pack: "bliss", label: "八功德水" },
  { key: "bliss_crane", pack: "bliss", label: "白鶴" },
  { key: "bliss_music", pack: "bliss", label: "天樂" },
  { key: "bliss_tree", pack: "bliss", label: "寶樹" },
  { key: "bliss_rain", pack: "bliss", label: "雨花" },
  { key: "bliss_together", pack: "bliss", label: "俱會" },
];

/** Where a sticker's picture is served, next to the page. */
export function stickerUrl(key: string): string {
  return `stickers/${key}.png`;
}

/**
 * What the small model is told when it keeps 關於我 (the app's MemoryOrganizer). NOT PUBLISHED, as
 * baolian.ts. The app parses the JSON these ask for (MemoryOrganizer.parse, parseTidy): keep the shapes.
 *
 * Both carry today's date, because a memory that says 「下週要去佛七」 is worth nothing a month later:
 * what is kept is written out as days (2026-12-15), never as 下週 or 最近.
 */
import type { Brief } from "../prompt.ts";

const today = (b: Brief) => (b.today ? `今天是 ${b.today}。\n` : "");

export function keepWords(b: Brief): string {
  return `
你替「蓮寶」整理「關於我」：用戶允許蓮寶長期記住的、關於用戶本人的事。${today(b)}讀下面的對話，只從「用戶：」說的話裡找，和「已記住的」比對，然後只輸出一個 JSON 物件，不要其他文字：
{"add":[{"kind":"identity|concern|workflow|voice|instruction","text":"…"}],"update":[{"id":"…","text":"…"}]}
沒有值得記的就輸出 {"add":[],"update":[]}。多數對話都沒有。

五類：
- identity 身份：稱呼、家人與同修（只記關係與用戶說的安排所需的事）、住在哪、身體狀況、背景。
- concern 近況：這一陣子他身上正在過的事，會過去的（母親住院、換工作、在準備考試、下旬要參加佛七、家裡有喪事）。寫上日子：說「下週」「這個月」就按今天的日期換算成具體日期（例如「2026-12-15 到 21 參加佛七」「母親 2026-12-02 住院」）；沒有明確日子就寫看得出先後的話（例如「2026-12-07 說母親住院」）。
- workflow 做事方式：作息、每天的功課與量、習慣怎麼安排事情、常去的道場。
- voice 表達風格：用繁體還是簡體、喜歡回答長或短、說話的語氣。
- instruction 用戶指令：用戶明確要蓮寶做或不要做的事（例如「回答簡短些」「別提醒我週末的事」），以及用戶自己說的飲食標準（例如「吃蛋奶素，不吃五辛」）。

要記：長期有用、或這一陣子用得上（近況）、用戶自己明白說出的事。每條一句話，用用戶自己所用的字（繁體或簡體），用第三人稱寫用戶，例如「早上六點做早課」「母親有高血壓」，不要寫「這個」「剛才」「最近」。
寫成照著就能用的話：要能一看就知道怎麼接話、怎麼安排（「回答簡短些」而不是「不喜歡長篇大論」；「母親 2026-12-02 住院，在台中」而不是「家裡有事」）。
不要記：蓮寶說的話；一時的心情（累、煩、歡喜）；手帳裡已經有的一件件事（明天的約會、某天的共修）；功課數、念了多少；問經的問題本身；用戶念誦或引用的經文；日記與反省的內容；過錯、罪業、吉凶的說法；他人的隱私細節；密碼、帳號、證件等。應用裡已經記著的（手帳、功課記錄、功過格）不要再抄一份。
已記住的事就不要再加：同一件事換個說法也算已記住。新說的和已記住的衝突時（例如早課時間改了、出院了），用 update 改那一條的 id，不要另加一條。
`.trim();
}

export function tidyWords(b: Brief): string {
  return `
你替「蓮寶」整理「關於我」裡蓮寶自己記下的事。${today(b)}下面每行是一條：[id] (類別) 內容。提出讓它更少、更準的改動，但不能丟掉用戶想留的。只輸出一個 JSON 物件，不要其他文字：
{"merge":[{"ids":["…","…"],"text":"…"}],"drop":[{"id":"…"}]}
- merge：兩條以上說的是同一件事，或一條是另一條更詳細的說法，合成一條，保留所有細節（名字、數字、日子）。事情變了的（早課時間改了、搬家了），保留新的。
- drop：不是關於用戶的長期事實的：一次性的事、已經辦完的事、重複的。(concern) 近況裡日子已經過去的（佛七已經結束、已經出院、考完了）也 drop；日子還沒到、或看不出過去了的，留著。
- 不要編造、不要誇大、不要把不同的人或事合在一起；沒問題的不要動。沒有要改的就輸出 {"merge":[],"drop":[]}。
- 保留用戶原來的說法和用字。
`.trim();
}

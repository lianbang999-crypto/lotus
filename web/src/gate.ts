// The way in: signing in, signing up, a password forgotten, the recovery code, and turning sync on for an account
// that has none, so that the web is used with nothing but an account (the user, 11-20: 「登錄就能使用」).

import { Stop, type Vault } from "./vault.ts";
import { field, form, h, passwordBox, show, words } from "./ui.ts";

export type Way = {
  /** The vault this page works with, made for a borrowed computer or not. */
  start(borrowed: boolean): Promise<Vault>;
  current(): Vault;
  /** The vault is open: on to the journal. */
  enter(): Promise<void>;
};

/**
 * Every page of the way in: 蓮寶 itself on its lotus, palms together, beside the words on a computer and over them on a
 * phone, with the few things the web holds said once; then the page's own form.
 */
function page(title: string, lede: string | null, ...body: Node[]): void {
  show(h("main", { class: "gate" },
    h("aside", { class: "gateArt", "aria-hidden": "true" },
      h("img", { class: "gateLotus", src: "art/lotus-palms.png", alt: "", width: "396", height: "396", decoding: "async" }),
      h("ul", { class: "gateHolds" }, ...GATE_HOLDS.map((w) => h("li", {}, w)))),
    h("div", { class: "gateForm" },
      h("h1", {}, "蓮寶"), title ? h("h2", {}, title) : null, lede ? h("p", { class: "lede" }, lede) : null, ...body)));
}

/** What the web holds, in the words of the tabs: one quiet line each, never a promise of what it does for one. */
const GATE_HOLDS = ["手帳與日記", "念佛計數與功過格", "讀經、聽經", "和蓮寶說話"];

function borrowedBox(): { box: HTMLElement; input: HTMLInputElement } {
  const input = h("input", { type: "checkbox", id: "borrowed", "aria-describedby": "borrowed-words" }) as HTMLInputElement;
  return { box: h("label", { class: "check", for: "borrowed" }, input, h("span", { id: "borrowed-words" }, "這台電腦不是我的：不留下任何東西，關掉分頁就沒了")), input };
}

/** Where a sign-in, a sign-up or a reset goes next. */
async function onward(way: Way, run: () => Promise<void>, email?: string): Promise<void> {
  try {
    await run();
  } catch (err) {
    if (!(err instanceof Stop)) throw err;
    if (err.why === "start") return err.mailed && email ? verifyPage(way, email) : startPage(way);
    if (err.why === "recovery") return recoveryPage(way, err.message);
    throw err;
  }
  await way.enter();
}

export function signInPage(way: Way, note = "", signUp = false): void {
  const login = field("username", "手機號或郵箱", "text", "username");
  login.setAttribute("inputmode", "email");
  const pw = passwordBox("密碼", signUp ? "new-password" : "current-password");
  const borrowed = borrowedBox();
  const { form: f, said } = form(signUp ? "註冊" : "登入", [login, pw.box, borrowed.box], async () => {
    const name = login.value.trim();
    const vault = await way.start(borrowed.input.checked);
    if (signUp) await onward(way, () => vault.register(name, pw.input.value), name.includes("@") ? name : undefined);
    else await onward(way, () => vault.signIn(name, pw.input.value));
    pw.input.value = "";
  });
  said.textContent = note;
  page("", signUp ? "用手機號或郵箱註冊。手機上的蓮寶用同一個帳號登入，就是同一份手帳。" : "用蓮寶的帳號登入，手帳、筆記就在這裡。",
    f,
    h("div", { class: "ways" },
      h("button", { type: "button", class: "link", onclick: () => signInPage(way, "", !signUp) }, signUp ? "已經有帳號，登入" : "還沒有帳號，註冊"),
      signUp ? null : h("button", { type: "button", class: "link", onclick: () => resetPage(way) }, "忘了密碼")),
    h("p", { class: "quiet" }, "密碼只在這台電腦上用來算出鑰匙，不會送出去；手帳在這裡才解開。這一頁的程式每次從我們的伺服器來，原始碼公開，可以核對。"),
  );
  login.focus();
}

function verifyPage(way: Way, email: string): void {
  const code = field("one-time-code", "驗證碼", "text", "one-time-code");
  code.setAttribute("inputmode", "numeric");
  const { form: f } = form("驗證", [code], async () => {
    await way.current().verifyEmail(email, code.value);
    startPage(way);
  });
  page("驗證郵箱", `驗證碼寄到了 ${email}。驗證後，忘了密碼時才能用郵箱找回。`, f,
    h("button", { type: "button", class: "link", onclick: () => startPage(way) }, "稍後再說"));
  code.focus();
}

/** Sync for an account that has none: the plain words, then the recovery code, then nothing more. */
function startPage(way: Way): void {
  page("打開同步", null,
    h("ul", { class: "plain" },
      h("li", {}, "手帳、筆記、念佛數目、關於我和對話，會加密後存在蓮寶的服務上；手機上的蓮寶用同一個帳號登入、打開同步，就是同一份。"),
      h("li", {}, "鑰匙由你的密碼算出來，只在你的裝置上。服務上存的那份，我們讀不到。"),
      h("li", {}, "服務看得到的只有：哪個帳號、存了多少、什麼時候改的。"),
      h("li", {}, "忘了密碼，用恢復碼或一台還登入著的裝置就能找回；兩樣都沒有，服務上那份就誰也打不開了。")),
    h("button", { type: "button", class: "primary wide", onclick: () => codePage(way, way.current().beginSync(), () => way.enter()) }, "開始"),
    h("button", { type: "button", class: "link", onclick: async () => { await way.current().giveUp(); signInPage(way); } }, "改天再說"),
  );
}

/** A recovery code, shown once: written down or copied, and only then kept by the service. */
export function codePage(way: Way, code: string, then: () => Promise<void> | void, title = "恢復碼"): void {
  const said = h("p", { class: "said", role: "status" });
  const kept = h("button", { type: "button", class: "primary wide", onclick: async () => {
    kept.setAttribute("disabled", "");
    said.textContent = "";
    try {
      await way.current().keepCode();
      await then();
    } catch (err) {
      if (err instanceof Stop && err.why === "recovery") return recoveryPage(way, err.message);
      said.textContent = words(err);
      kept.removeAttribute("disabled");
    }
  } }, "我抄好了");
  const copied = h("span", { class: "quiet-inline", role: "status" });
  page(title, "請抄下來，或存進密碼管理器。忘了密碼時，要靠它才能打開服務上那份。它只顯示這一次。",
    h("p", { class: "code-shown", "aria-label": code.split("-").join(" ") }, ...code.split("-").map((g) => h("span", {}, g))),
    h("div", { class: "ways" },
      h("button", { type: "button", class: "pill", onclick: async () => {
        try {
          await navigator.clipboard.writeText(code);
          copied.textContent = "複製了";
        } catch {
          copied.textContent = "這個瀏覽器不讓複製，請抄下來。";
        }
      } }, "複製"), copied),
    kept, said,
  );
}

function recoveryPage(way: Way, message: string): void {
  const code = h("input", { type: "text", autocomplete: "off", spellcheck: "false", placeholder: "XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX", "aria-label": "恢復碼", class: "code" }) as HTMLInputElement;
  const { form: f } = form("打開", [code], async () => {
    await way.current().openWithRecovery(code.value);
    await way.enter();
  });
  page("", message, f, h("button", { type: "button", class: "link", onclick: async () => { await way.current().giveUp(); signInPage(way); } }, "改天再說"));
  code.focus();
}

function resetPage(way: Way): void {
  const email = field("email", "郵箱", "email", "email");
  const borrowed = borrowedBox();
  const { form: f } = form("寄驗證碼", [email, borrowed.box], async () => {
    const vault = await way.start(borrowed.input.checked);
    await vault.askReset(email.value.trim());
    resetCodePage(way, email.value.trim());
  });
  page("忘了密碼", "填註冊時的郵箱，或後來驗證過的郵箱。", f, h("button", { type: "button", class: "link", onclick: () => signInPage(way) }, "回去登入"));
  email.focus();
}

function resetCodePage(way: Way, email: string): void {
  const code = field("one-time-code", "驗證碼", "text", "one-time-code");
  code.setAttribute("inputmode", "numeric");
  const pw = passwordBox("新密碼", "new-password");
  const { form: f } = form("設新密碼", [code, pw.box], () => onward(way, () => way.current().resetPassword(email, code.value, pw.input.value)));
  page("設新密碼", `如果 ${email} 有帳號，驗證碼已經寄到了。`, f,
    h("p", { class: "quiet" }, "設了新密碼以後，服務上那份還鎖在舊密碼下：要用開同步時抄下的恢復碼打開，或在還登入著的手機上用新密碼登入一次。"),
    h("button", { type: "button", class: "link", onclick: () => signInPage(way) }, "回去登入"));
  code.focus();
}


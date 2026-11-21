// 帳號 on the web, as 設定 › 帳號 holds it on the phone: who is signed in, a new password, a new recovery code,
// signing out, and at the foot what deletes (the vault's copy, the account), each asked once.

import { codePage, signInPage, type Way } from "./gate.ts";
import { ask, form, h, passwordBox, say } from "./ui.ts";

/** One thing to do, folded until opened, so the page is a few plain rows. */
function fold(title: string, ...body: Node[]): HTMLElement {
  return h("details", { class: "fold" }, h("summary", {}, title), h("div", { class: "foldBody" }, ...body));
}

export function accountView(way: Way, login: string, signOut: () => Promise<void>): HTMLElement {
  const vault = way.current();

  const oldPw = passwordBox("原來的密碼", "current-password");
  const newPw = passwordBox("新密碼", "new-password");
  const change = form("改密碼", [oldPw.box, newPw.box], async () => {
    await vault.changePassword(oldPw.input.value, newPw.input.value);
    oldPw.input.value = newPw.input.value = "";
    say("密碼改好了。手機上的蓮寶下次要用新密碼登入。");
  });

  const codePw = passwordBox("密碼", "current-password", "recode-password");
  const recode = form("換新的恢復碼", [codePw.box], async () => {
    const code = await vault.newRecoveryCode(codePw.input.value);
    codePw.input.value = "";
    codePage(way, code, async () => {
      await way.enter();
      say("新的恢復碼存好了，舊的那個不能用了。");
    }, "新的恢復碼");
  });

  const deletePw = passwordBox("密碼", "current-password", "delete-password");
  const remove = form("刪除帳號", [deletePw.box], async () => {
    if (!(await ask("刪除這個帳號？積分、放生池和服務上同步的那份都會刪掉，不能復原。手機上的資料和備份不受影響。", "刪除帳號"))) return;
    await vault.deleteAccount(deletePw.input.value);
    signInPage(way, "帳號刪除了。");
  });

  return h("section", { class: "account" },
    h("p", { class: "who" }, h("small", {}, "登入的帳號"), h("strong", {}, login)),
    fold("改密碼", change.form),
    fold("換新的恢復碼", h("p", { class: "quiet" }, "舊的恢復碼找不到了，就換一個新的；換了以後舊的不能再用。"), recode.form),
    h("button", { type: "button", class: "row-button", onclick: signOut }, "登出這台電腦"),
    h("div", { class: "danger" },
      h("button", { type: "button", class: "link", onclick: async () => {
        if (!(await ask("刪除服務上同步的那份？每台裝置上的資料都留著；再打開同步時，會從一台裝置重新送上去。這台電腦會登出。", "刪除"))) return;
        try {
          await vault.eraseVault();
          signInPage(way, "服務上那份刪了。");
        } catch (err) {
          say(err instanceof Error ? err.message : "沒有刪成，請再試一次。");
        }
      } }, "刪除服務上的那份"),
      fold("刪除帳號", remove.form)),
  );
}

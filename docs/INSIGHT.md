# 幫助改進蓮寶 — what the app tells the project, and how it is read

Decided by the user on 2026-11-21 for the beta: the project should know its users well enough to improve the app
(「完善對用戶的畫像和了解」), crashes should come in by themselves, and it is on by default. The condition kept: it is
**said**, once, on the first open after it comes, with 知道了, turned off in 設定 › 意見回饋, and written in
`site/privacy.html` in the same release. Revisit before a store listing (Google Play's Data safety form, and the
mainland's 個人信息保護法, ask for consent rather than notice).

## Sent (while 幫助改進蓮寶 is on)

| What | Where on the phone | To |
|---|---|---|
| Pages opened by kind, and which book, article, series or agent (`open:journal`, `book:wenchao`, `agent:baolian`) | `UsageLog`, `Route.usageKeys` | `/v1/usage` |
| Seconds each tab was in sight (`secs:nianfo`), app opens (`app.open`) | `UsageLog.showing/away` | `/v1/usage` |
| Records made a day by kind (`made:todo`; never 功過格 or reflections), questions by agent (`asked:baolian`) | read from Room at send time | `/v1/usage` |
| Each day's whole recitation (one number, all 功課 together) | `recitation_session` | `/v1/usage` |
| Brand, model, Android API, locale, interface script, font scale, screen dp, dark, look, script, journal view, practice modules, reader font/paper/mode/size, signed in, own key | `AppContainer.usageProps` | `/v1/usage` |
| A crash: trace, version, Android, model | `CrashNote` | `/v1/crash` |

A report carries the last 14 days as totals; the service keeps the latest per install and day (`usage_days`), joined to
the account when signed in, for 180 days. Crashes are kept 180 days, at most 20 per install a day.

## Never sent

What any record, diary, note, photo or conversation says; 功過格 beans and lines; 關於我; the vow; where the phone is.

## Read on lotus.foyue.org/admin

- 數據 › 使用情況: phones reporting a day, come back after 1, 7 and 30 days, recitation and crashes a day, what is used and by
  how many phones, how phones are set.
- 用戶: accounts (searched by phone, email or id) and phones; one page each: credits, unlocks, the credit record, payments,
  sync usage, its phones and their settings, its use over 30 days, its feedback and crashes. Actions: credits given or
  taken with a reason (kind `admin`, shown in the app as 蓮寶送的 / 蓮寶收回), every session ended, the account stopped with a
  reason it is told at sign-in (or let go again), the account deleted (as its own deletion does), a phone's reports deleted.
- 閃退: grouped by the deepest cause and the app's first frame (`crashKey`), most phones first.
- 全部回饋: by state, kind, source, version, words, with a log; a status shared with its 蓮友園地 post, a private note, a reply
  mailed to a writer who left an email (kept under the message), and deletion with its post.

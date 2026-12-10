# 幫助改進蓮寶 — what the app tells the project, and how it is read

Decided by the user on 2026-11-21 for the beta: the project should know its users well enough to improve the app
(「完善對用戶的畫像和了解」), crashes should come in by themselves, and it is simply sent. The user, 11-21, asked for no
first-open dialog and no switch in 設定 › 意見回饋 during the beta; it is written in `site/privacy.html`. Revisit before a store listing (Google Play's Data safety form, and the
mainland's 個人信息保護法, ask for consent rather than notice).

## Sent (always, during the beta)

| What | Where on the phone | To |
|---|---|---|
| Pages opened by kind, and which book, article, series or agent (`open:journal`, `book:wenchao`, `agent:baolian`) | `UsageLog`, `Route.usageKeys` | `/v1/usage` |
| Seconds each tab was in sight (`secs:nianfo`), app opens (`app.open`) and the hour of the phone's clock each came at (`hour:07`, 0.3.6 on) | `UsageLog.showing/away/opened` | `/v1/usage` |
| Records made a day by kind (`made:todo`; never 功過格 or reflections), questions by agent (`asked:baolian`) | read from Room at send time | `/v1/usage` |
| Each day's whole recitation (one number, all 功課 together) | `recitation_session` | `/v1/usage` |
| Which build (`store`: site or play) and the app that installed it (`installer`, `getInstallSourceInfo`: a browser, WeChat, a store), 0.3.6 on | `AppContainer.usageProps` | `/v1/usage` |
| Brand, model, Android API, locale, interface script, font scale, screen dp, dark, look, script, journal view, practice modules, reader font/paper/mode/size, signed in, own key | `AppContainer.usageProps` | `/v1/usage` |
| How long each chat round took, in buckets (`chat.ask.first:3`, `chat.do.done:8`; 1/2/3/5/8/15/30 seconds), and the rounds that wrote nothing but called a tool (`chat.ask.tools`), 0.3.11 on | `UsageLog.round`, from `OpenAiCompatModel` | `/v1/usage` |
| A crash: trace, version, Android, model | `CrashNote` | `/v1/crash` |

A report carries the last 14 days as totals; the service keeps the latest per install and day (`usage_days`), joined to
the account when signed in, for 180 days. Crashes are kept 180 days, at most 20 per install a day.

## 下載渠道

The site's download button carries `?from=` to the APK: a word put in a link the project shared (`lotus.foyue.org/?from=qun1`,
kept for the visit in sessionStorage), else the app whose browser it is in (wechat, qq, weibo, douyin, xiaohongshu, …), else
the referring site's host, else `direct`. The service keeps it as a plain name (`sourceOf`, at most `SOURCES_MAX` names, the
rest `other`) by day in `downloads_from`, with no id; 數據 shows it for the range in view.

## Never sent

What any record, diary, note, photo or conversation says; 功過格 beans and lines; 關於我; the vow; where the phone is.

## Read on lotus.foyue.org/admin

- 數據, by day, week (from Monday), month or year (按日/按週/按月/按年) over the last 7, 30, 90 or 365 days (`range`; both kept in
  that browser; the usage sections reach 180 days at most, the 其他 tables 31): this period against the
  last; 來了多少人 (phones in use, new phones, phones that reached the service, downloads, installs, accounts); 用了什麼
  (questions, recitation, the pond, income, model cost, crashes, feedback); 誰在用 (each property of the last week's phones as
  shares); 多常用 (stickiness, days used of the last 30, the hour the app is opened); 留不留得住 (back after 1, 7, 30 days, gone two
  weeks, and a weekly cohort table); 需要什麼 (share of phones using each tab and feature, what those who stayed used in their
  first week against those who left, and 蓮友園地's most wanted); the earlier 30-day tables under 其他.
  Weeks, months and years outlive the rows: `Quota.rollup` (at each look and in the nightly cron, before pruning) writes each
  day's sums to `daily` (no id in it, kept for good) while all that day's rows are there, and the phones each week, month and
  year saw to `period_phones`, which only grows, as a count of phones is not a sum of days. So a period's phones are known only
  from when its rows were still kept: usage 180 days, the service's own counts 31.
- 用戶: accounts (searched by phone, email or id) and phones; one page each: credits, unlocks, the credit record, payments,
  sync usage, its phones and their settings, its use over 30 days, its feedback and crashes. A phone in the list says what
  it did on its last day in a line (`doingOf`: opens, time in sight, 念佛, and the three places it went most). A page shows
  **每天在做什麼**, a row a day (a row a day a phone when an account has more than one): opens, time in sight, 念佛,
  questions, records made, and where it went most; with it, 每天打開 App, 什麼時候打開 (the hour of the phone's own clock)
  and, for an account with several phones, each phone's own settings and 30-day totals side by side, since an account's
  phones are not one phone. All of it is counts: what was written, read or said is never sent and so is never there.
  Actions: credits given or
  taken with a reason (kind `admin`, shown in the app as 蓮寶送的 / 蓮寶收回), every session ended, the account stopped with a
  reason it is told at sign-in (or let go again), the account deleted (as its own deletion does), a phone's reports deleted.
- 閃退: grouped by the deepest cause and the app's first frame (`crashKey`), most phones first.
- 全部回饋: by state, kind, source, version, words, with a log; a status shared with its 蓮友園地 post, a private note, a reply
  mailed to a writer who left an email (kept under the message), and deletion with its post.

# update — the site APK's own updates

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`update/Updates` the site's APK's own updates (no store in between; Google Play's build never looks, `Flavor.UPDATES_ITSELF`, and its version line in 設定 only says the version): release.json from the service
(`/v1/app/release.json`, the same file the site's download button reads) is read at most every six hours
in release builds; a newer version is one quiet row in 設定, a dot on its button in the side panel, and one line
on the 蓮寶 page (新版本 · 更新) until it is taken or put aside with ✕ (`Settings.updateSetAside`, that version never again), nothing more. The version stands quiet at the foot of 設定 (`VersionLine`); a tap looks now and says what it found (`Checked`). 更新 downloads it, checks size and SHA-256, and hands it to Android's installer
(`installApk`, `InstallReceiver`), which asks the user; the data stays, as the key is the same. On Wi-Fi (an unmetered
network) a version not put aside comes down by itself (`fetchQuietly`, said nowhere but 設定 meanwhile; a failure is
silent and tried at the next look) and, once checked, is asked about once on the 蓮寶 page (`UpdateOffer`: its number,
the lines of release.json's `notes`, 安裝 or 以後, `Settings.updateOffered`), then stays the line; nothing installs
without 安裝. The notes are `tools/release/notes.txt`, rewritten for every version; `publish-app.sh` refuses without them.

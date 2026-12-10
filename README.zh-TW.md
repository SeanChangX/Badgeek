# Badgeek

[English](README.md) · **繁體中文** · [简体中文](README.zh-CN.md)

*Badgeek，吧唧客：badge（吧唧）+ geek（極客）。*

把你自己的照片、GIF 和短影片放到 **E-Badge** 藍牙吧唧上。
Badgeek 離線就能使用，不需要帳號，也不會連到吧唧廠商的雲端。

<p>
  <img src="docs/images/home.png" width="240" alt="已連接吧唧的首頁">
  <img src="docs/images/editor.png" width="240" alt="使用圓形螢幕外框的編輯器">
  <img src="docs/images/dark-zh-tw.png" width="240" alt="繁體中文深色主題">
</p>

## 功能

- **照片、拍照、GIF 與影片。** 拖曳、雙指縮放，把畫面框進 360 × 360 的圓形螢幕；動畫的預覽就是吧唧上的播放效果。
- **GIF 與影片的剪輯和變速。** 跟 Google 相簿一樣的影片條加選取框：拖兩端剪輯、拖中間移動，長影片拖影片條捲動；0.5× 到 2× 播放，不超過吧唧的 9 秒上限。
- **一次多張照片。** 最多選 20 張，個別調整、排序，逐張傳送或做成**輪播**（2 到 9 張，每張 1 到 5 秒）。
- **文字跑馬燈。** 輸入文字，選樣式（向左、向上、閃爍、靜止）、字型（內建五種，也能加入自己的 .ttf / .otf）、任意顏色、字號與速度（每輪 1 到 10 秒）。
- **濾鏡與貼紙。** 七種色彩濾鏡；表情貼紙可以拖動、雙指縮放和旋轉。
- 以 90° 為單位**旋轉**照片。
- **傳送時掌握狀況。** 傳送前就知道檔案大小和大約時間；隨時可以停止傳送，吧唧會保留原本的畫面。
- **最近傳送。** 傳過的內容都留著，可以再傳一次、多選分享或刪除，也能匯出、匯入備份檔。
- **多個吧唧。** 記住每個連過的吧唧，可以自己取名；名字只存在 App 裡，因為吧唧本身沒有可以顯示的名稱。
- **用起來順手。** 淺色、深色主題，九種主題色、任意 hex 色號或桌布配色，四種 App 圖示；英文、繁體中文、簡體中文。
- **手機、平板、摺疊機。** 版面會配合螢幕大小與大字體調整。
- **示範模式。** 沒有吧唧也能把每個功能玩一遍。
- **診斷記錄。** 看得懂的英文記錄，出問題時可以直接分享。

## 安裝

1. 用 Android 手機（Android 13 以上）打開[最新版本](https://github.com/SeanChangX/Badgeek/releases/latest)。
2. 下載 `badgeek_<版本>_android_universal.apk` 並開啟。如果 Android 詢問，允許從瀏覽器安裝 App。
3. 打開 Badgeek，開啟吧唧，點「連接吧唧」。

Release 也附有 `SHA256SUMS`，可以用來核對下載的檔案（`sha256sum -c SHA256SUMS`）。

## 從原始碼建置

需要 JDK 21 和 Android SDK（platform 37.2）。

```bash
./gradlew :protocol:test :app:testDebugUnitTest   # 測試
./gradlew :app:assembleRelease                    # 輸出在 app/build/outputs/apk/release/
```

**正式版建置**會從 repo 根目錄的 `keystore.properties`（已被 git 忽略）讀取簽章設定，或讀取
`BADGEEK_KEYSTORE`、`BADGEEK_KEYSTORE_PASSWORD`、`BADGEEK_KEY_ALIAS` 和 `BADGEEK_KEY_PASSWORD`；
兩者都沒有時，release 版會用 debug 金鑰簽章。

```properties
storeFile=../signing/badgeek-release.jks
storePassword=…
keyAlias=badgeek
keyPassword=…
```

推送 `v*` 標籤會觸發 release 工作流程，需要把同樣的值設成 repository secrets
（金鑰庫以 Base64 存成 `BADGEEK_KEYSTORE_BASE64`）。

### 專案結構

| 路徑 | 內容 |
|---|---|
| `protocol/` | 純 Kotlin：封包、訊息、`.bin` 格式和模擬吧唧。不依賴 Android，可直接用於 Kotlin Multiplatform。 |
| `app/` | Android App：Jetpack Compose 介面、藍牙 LE 連線、媒體處理。 |
| `docs/protocol.md` | 吧唧通訊協定（英文），附證據和待確認事項。 |

## 目前狀態

協議來自分析原廠 App，並以社群在實機上驗證過的
[stu43005 規格](https://github.com/stu43005/e-badge-web-uploader)修正。Badgeek 已在 Samsung Galaxy S25+
（Android 17）上用真的吧唧測試過：照片、動畫、輪播、文字跑馬燈、停止傳送與多個吧唧。
遇到問題時，打開「**設定 → 診斷記錄**」分享記錄，並[回報問題](https://github.com/SeanChangX/Badgeek/issues)。

## 聲明

Badgeek 是獨立專案，與吧唧廠商沒有任何關係，也未獲其背書。各產品名稱屬於其所有者。

## 授權

[MIT](LICENSE)

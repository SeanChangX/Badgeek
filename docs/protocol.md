# E-Badge Bluetooth protocol

How the E-Badge (advertised as `E-Badge`) is driven over Bluetooth LE. Badgeek implements this
in [`protocol/`](../protocol/src/main/kotlin/io/github/seanchangx/badgeek/protocol).

The protocol was reconstructed for interoperability by static analysis of the vendor app
(`com.rubyoung.monokaro` 3.2.6, Dart 3.13.7 AOT, arm64). No vendor code is included in this
repository. Hardware verification is still pending; see section 8.

> **Hardware-verified corrections.** The community spec by
> [stu43005/e-badge-web-uploader](https://github.com/stu43005/e-badge-web-uploader/blob/main/SPEC.md),
> verified against a real badge, corrects several points of the static analysis below. Badgeek
> follows the verified behaviour:
>
> | Topic | Verified behaviour |
> |---|---|
> | JPEG | Baseline **4:4:4** only. A 4:2:0 JPEG (Android `Bitmap.compress`, browsers) is stored but never displayed. Badgeek ships its own encoder (`Jpeg444`). |
> | Static picture | Command **6** with the `IMB` container. |
> | Animation header | `0x04` = 24 (constant), `0x0C` = per-frame delay in ms (**never 0**: the badge hangs), `0x10` = `"200m"`, `0x14` = total length − 1, `0x18` = `"0000"`, `0x1C` = 0. At least two frames. Longest clip 9 s. |
> | Activation (`devname`) | The community spec describes a "set name" message with type 26 and an escaped inner string. Sent from Badgeek 0.1.2 on real hardware, it left the badge reporting an **empty** `devname` (2026-12-08). `devname` is not a display name: the vendor app writes a random 15-character ID once to mark the badge activated, and nothing on the badge shows it. Badgeek therefore keeps names in the app, and when a badge reports an empty `devname` it sends the vendor's own type-13 message byte for byte (§3). |
> | Status | `A0 | 0D | 00 | LEN(BE) | JSON | A1`, pushed about once a second. `allspace`/`freespace` are in KB; `size` is the number of stored items. |
> | Advertising | Name `E-Badge`, service UUID `0xAF30` in the advertisement. |
>
> Where this document disagrees with the table, the table wins.

**Evidence tags.** **[O]** observed in the vendor code (with the `libapp.so` address).
**[D]** derived from observed code. **[U]** unknown.
Integer values inside Dart code are tagged (×2); every value below is already untagged.

## 1. GATT

| Item | Value | Evidence |
|---|---|---|
| Advertised name | Name matched against `"E-Badge"`. The match is very likely case-insensitive: both sides go through a String method before comparing. Whether it is equality or contains is [U]. | [O] 0x44a3a4 (PP+0x24370), compare at 0x44a3d0; [D] for the match rule |
| Service | `0000bb00-0000-1000-8000-00805f9b34fb` (16-bit `bb00`) | [O] 0x7012e8 |
| Write characteristic | `bb01`, stored to `sRa.field_2b`. The app writes **only** to this one. | [O] 0x70144c → 0x701474 |
| Notify characteristic | `bb02`. It must have the notify property. | [O] 0x7013c4, property check 0x7013e8–0x701420 |
| Missing-attribute errors | `"bluetooth service not found"` / `"write characteristic not found"` / `"notify characteristic not found"` | [O] 0x701530 / 0x701550 / 0x7014f0 |
| CCCD | `0x2902`. FBP `setNotifyValue(true)` is called on bb02 after discovery. | [O] 0x701604, PP+0x24228 |
| Write type | **Write Without Response** (FBP `sva.withoutResponse`, index 1), `allowLongWrite=false` | [O] 0x702538–0x702548 |
| Write timeout | 15 s (raw 0xf passed to FBP's write timeout) | [O] 0x702708; [D] unit is seconds (FBP default) |
| MTU | `requestMtu(512)`: raw 0x200 stored in the request at 0x7006bc. The caller passes Smi 0x400 = 512 at 0x703d3c. A ~350 ms pre-delay comes from the FBP double 0.35 (PP+0x23f18). | [O]; [D] the pre-delay unit |
| Negotiated MTU lookup | Read from FBP's per-device MTU map. Defaults to **23** if the device is absent and **512** if no device object exists. | [O] 0x446ec0 (`r0 = 23`), 0x446c84 (`r2 = 512`, raw) |

## 2. Packet framing (app → badge, on bb01)

Two callers build every outgoing message the same way:
- Chunker: `0x4464d4(chunkSize, Uint8List data, int cmd)`.
- Packet builder: `0x446714(total, remaining, chunk, cmd)`.

### 2.1 Sizes ([O] 0x446c2c)

```
mtu          = negotiated MTU (see §1)
payloadBytes = mtu - 3 - 9 - 4     // ATT header 3, packet overhead 9, safety margin 4
if payloadBytes <= 0: payloadBytes = 11   // log: "fallback to 20-byte ATT payload"
packetBytes  = payloadBytes + 9           // so ≤ mtu-7
```

With MTU 512 this gives 496 payload bytes and 505-byte packets. With MTU 23 it gives 7 and 16.

### 2.2 Chunking ([O] 0x4464d4–0x4466c8)

```
total = (len > payloadBytes) ? ceil(len / payloadBytes) : 1
totalField = (total >= 2) ? total : 0           // a single-packet message sends 0 here
for i in 0..total-1:
    chunk = data[i*payloadBytes : min((i+1)*payloadBytes, len)]
    send packet(totalField, total - i - 1, chunk, cmd)
```

### 2.3 Packet layout (all multi-byte fields **big-endian**) ([O] 0x446714–0x4469f4, 0x446a10)

| Off | Size | Field | Value |
|---|---|---|---|
| 0 | 1 | magic | `0xB0` ([O] 0x446774) |
| 1 | 1 | cmd/type | `cmd & 0xFF`: 13 settings; 3, 5 or 6 file (§3) |
| 2 | 2 | total | Packet count of this message. **0 when the message fits in one packet.** |
| 4 | 2 | remaining | `total - i - 1`, counting down to 0 on the last packet. Also 0 for a single packet. |
| 6 | 2 | len | Number of data bytes in this packet |
| 8 | len | data | The chunk |
| 8+len | 1 | checksum | `(-(Σ bytes[0 .. 8+len-1])) & 0xFF`: two's-complement of the byte sum over header and data. Every byte of the packet, checksum included, sums to 0 mod 256. |

There is no CRC, no sequence number besides `remaining`, and no per-packet ACK.

### 2.4 Pacing and flow control
- **File messages:** `await Future.delayed(50 ms)` before **each** packet (Duration 0xc350 µs, Obj!la@3baf91). Each write awaits FBP write completion. [O] 0x70a3b8–0x70a430
- **Settings message:** packets go back-to-back with no delay. [O] 0x7022c0–0x70236c
- **No application-level ACK, retry, or resend.** A failed write throws. The upload returns false and the UI shows `send_failed` / "传输失败". [O] 0x70a44c–0x70a4c8, 0x70a29c
- After the last file packet, the app waits 100 ms (Obj!la@3baee1 = 0x186a0 µs), then resets progress to 0. [O] 0x70a4cc–0x70a4ec
- Completion is decided by the app alone: all writes succeeded. No completion notification is awaited. [O]

## 3. Commands (message payloads before chunking)

Only **two** kinds of message are ever written. The only callers of the write routine 0x702438 are 0x702350 (settings) and 0x70a430 (file). [O] by scanning every `bl` in `.text`.

| cmd byte | Name | Payload bytes (UTF-8 unless noted) | Builder |
|---|---|---|---|
| 13 (0x0D) | Settings / set device name | `{"type":13,"filename":"` + JSON + `"}`, where JSON = `jsonEncode({"type":13,"bglight":0,"breather":0,"devname":NAME})` | [O] 0x446f98 |
| 3 | Static image file | `{"type":3,"data":` + raw `.bin` bytes + `}` | [O] 0x451adc, type from 0x703e48 |
| 5 | Animation file (≥2 frames) | `{"type":5,"data":` + raw animation `.bin` + `}` | [O] 0x451adc, 0x703e98–0x703eb8 |
| 6 | Animation source that decoded to 1 frame | `{"type":6,"data":` + raw single-image `.bin` + `}` | same |

**Settings payload details** [O]:
- The inner JSON really is embedded **unescaped** inside the outer string. The nested quotes make the result invalid JSON. Example with name `ABCDEFGHIJKLMNO` (89 bytes):

  ```
  {"type":13,"filename":"{"type":13,"bglight":0,"breather":0,"devname":"ABCDEFGHIJKLMNO"}"}
  ```

  As one packet: `b0 0d 00 00 00 00 00 59 <89 bytes> 9b`, 98 bytes total. The firmware presumably scans for keys. Byte-exact replication is the safe choice.
- `bglight` and `breather` are always 0. Key order is type, bglight, breather, devname. There are no spaces.

**File payload details** [O]:
- `{"type":T,"data":`, then the file bytes verbatim (binary, not base64 or escaped), then `}`.
- `T` is the decimal ASCII form of the same value as packet byte 1.

**Type selection** ([O] 0x703ddc):
- The source enum `jIa` is: unknown=0, webp=1, animatedWebp=2, avif=3, animatedAvif=4, webmVp9=5.
- `webp` → static path → type 3.
- `animatedWebp` → animation packer → type 6 if the frame count is 1, else type 5. (`animatedAvif` gives the toast "暂时不支持 avif 格式" and frames stay empty.)
- Any other source → toast "类型错误" and nothing is sent.

Not present in v3.2.6 [O by absence of other write callers]:
- Query space, delete or list files, and play order.
- Any explicit "start" or "end" transfer command.

## 4. Badge → app notifications (bb02)

Handler chain: `listen` closure 0x701bbc → microtask 0x4460a8 → 0x701c88 → 0x701ee0 → parser 0x4471d8.

1. **One-shot** [O] 0x701bbc: on the **first** notification the app:
   - cancels the subscription;
   - calls `setNotifyValue(false)` on bb02;
   - processes that single value.

   Later notifications are therefore never read. This means **no ACKs are consumed during file transfer**.
2. Validation [O] 0x701c88–0x701d80:
   - If the value is empty or shorter than 5 bytes, the app logs `"Invalid data received"` and drops it. ([D] the empty-check selector)
   - If `value[1] != 13` (0x0D), the app silently ignores it.
3. Payload [O] 0x701d84–0x701e54:
   - Text is `value.sublist(5)`, decoded to a String ([U] exact codec).
   - It is truncated after the `}` found by a String search (first or last occurrence [U]).
   - The result goes to `jsonDecode` and is cast to `Map<String,dynamic>`.
   - On exception: `"JSON parsing error: "`.
4. Device-info fields ([O] 0x4471d8 → object `tRa`):

| Key | Type | Default if wrong type or missing |
|---|---|---|
| `devname` | String | `"Unknown"` |
| `size` | any, `.toString()` | `"Unknown"` |
| `allspace` | int | 0 |
| `freespace` | int | 0 |
| `brand` | int | 0 |

Bytes 0, 2, 3 and 4 of the notification are not inspected [O]. Their meaning is [U]. The badge's response header is **not** the 8-byte `B0` header: the payload starts at offset 5.

## 5. Flows

### 5.1 Connect (before every upload; YPa closure 0x6fe3c0–0x6fe63c)
1. Scan and match the name "E-Badge". Connect with FBP. `requestMtu(512)` on Android.
2. `discoverServices`. Find `bb00`, notify char `bb02`, and write char `bb01` [O] 0x70121c.
3. `setNotifyValue(true)` on bb02 and listen (one-shot, §4) [O] 0x7015a8.
4. The app writes **nothing** to trigger device info. The badge is expected to push it after notifications are enabled ([D]: no write precedes it).

### 5.2 Device-info / "activation" (0x701ee0 → 0x702058)
1. Parse device info (§4).
2. If `devname` is **non-empty**: store and log `deviceId:`. Done.
3. If `devname` is **empty**, and this has not already run this session (flag `sRa.field_2f`):
   - a. Generate a random 15-character name from the alphabet `ModuleSymbhasOwnPr-0123456789ABCDEFGHNRVfgctiUvz_KqYTJkLxpZXIjQW`. This is nanoid-style rejection sampling. [O] 0x44709c (raw 0xf), 0x4470cc.
   - b. Send the settings message (cmd 13) with that name (§3) [O] 0x702230.
   - c. Log `"设备名称已自动设定为: "`. Call the **cloud** event `activate_badge` (§7) [O] 0x7021a0 → 0x6dd334.

### 5.3 Upload a picture or animation (0x6fe494 → 0x703ddc, then 0x709320 → 0x70a04c → 0x70a2bc)
1. Convert the source to a `.bin` file (§6). The result is the record `({String path, int type})`. An empty path logs `"No bin files to send."`.
2. Read the whole file. Build `{"type":T,"data":` + bytes + `}` [O] 0x451adc.
3. Compute payloadBytes from the MTU. Chunk with cmd=T.
4. For each packet: wait 50 ms, write without response, update progress `(i+1)/n` [O] 0x70a3ec–0x70a400.
5. All writes OK → "writeCharacteristic success", toast `send_success`. Then save to local history (§7).

MD5 is **not** part of the protocol. `"Error calculating MD5 for "` (0x709fd4) sits in the history-saving path (0x709810 → 0x709ec0), after a successful send [D].

## 6. `.bin` file formats (little-endian; `str w`/`strh` on arm64)

### 6.1 Static image (types 3 and 6). Builder 0x44ac50(jpegFile, side). [O] 0x44ae2c–0x44b0c4

The total length is 36 + jpegLen.

| Off | Size | Value |
|---|---|---|
| 0 | 4 | ASCII `IMB\0` (0x49 0x4D 0x42 0x00) |
| 4 | 4 | u32 = 4 (offset of the frame header, i.e. self-offset) |
| 8 | 4 | u32 = jpegLen + 32 (frame record size) |
| 12 | 1 | 0x0B |
| 13 | 1 | 0x00 |
| 14 | 2 | u16 0 |
| 16 | 2 | u16 width = side |
| 18 | 2 | u16 height = side (the same value) |
| 20 | 4 | u32 = 36 (JPEG offset) |
| 24 | 4 | u32 jpegLen |
| 28 | 4 | u32 0 |
| 32 | 4 | u32 0 |
| 36 | n | baseline JPEG bytes |

Bytes 4–35 are a 32-byte **frame record** located at O=4. Its layout is the same as the animation frame record in §6.2.

`side`:
- Static images use 360: raw 0x168 at 0x705e68.
- The single-frame animation path uses the frame width (default 360).

**Static image pipeline** (0x705e10 → 0x7060dc):
- Decode.
- Cover-scale so the shorter side is 360, then **center-crop to 360×360** [O] 0x44c3a8 (double 360.0 at PP+0x8050; raw 0x168 / 0x2d0).
- Optionally apply a "texture" filter (0x44b1ac) when a settings value == `"texture"` [O] 0x44b0e8.
- JPEG encode. Quality is **93** by default and **96** if the image-quality setting == `"high"` [O] 0x44ea94 (tagged 0xba / 0xc0).

### 6.2 Animation (type 5). Writer 0x7047d4. [O] 0x7048c4–0x705228

Input: a directory of per-frame JPEGs named `i.toString().padLeft(4,'0') + ".jpg"`, so `0000.jpg`, `0001.jpg`, … [O] 0x705ac8–0x705b20. They are listed with `listSync`, filtered to files, and **sorted** by basename. N = number of files.

Header (32 bytes):

| Off | Size | Value |
|---|---|---|
| 0 | 4 | u32 0x12345678 (bytes `78 56 34 12`) |
| 4 | 4 | u32 = N*16 + 24 (= header + table length − 8) |
| 8 | 4 | u32 frameCount (decoded frame count passed in) |
| 12 | 4 | u32 frameTime (taken from the decoded frames; see note) |
| 16 | 12 | ASCII `"200ms".padRight(12,'0')` = `200ms0000000` ([O] 0x704b58–0x704c10; padRight confirmed in 0x6952fc) |
| 28 | 4 | u32 = totalFileLength − 1 (written last, 0x705228) |

Frame table, at offset 32. N entries of 16 bytes:

| Off | Size | Value |
|---|---|---|
| +0 | 12 | file basename padded to 12 with `'0'`, cut to 12 chars. [D] padRight via dynamic selector −0xfe0, e.g. `0000.jpg0000`. |
| +12 | 4 | u32 absolute offset of this frame's record |

Frame records start at 32 + N*16. They are contiguous, one per table entry, in sorted order. Each record has a 32-byte header followed by the JPEG:

| Off | Size | Value |
|---|---|---|
| +0 | 4 | u32 O (own absolute offset) |
| +4 | 4 | u32 **next** record's offset. For the last frame it is the **first** record's offset (circular list). Initially jpegLen+32, then overwritten [O] 0x7051b0–0x7051dc. |
| +8 | 1 | 0x0B |
| +9 | 1 | 0x00 |
| +10 | 2 | u16 0 |
| +12 | 2 | u16 width |
| +14 | 2 | u16 height |
| +16 | 4 | u32 O + 32 (JPEG offset) |
| +20 | 4 | u32 jpegLen |
| +24 | 4 | u32 0 |
| +28 | 4 | u32 0 |
| +32 | n | JPEG |

Total = 32 + 16N + Σ(32 + jpegLen_i).

**Animation parameters** (0x703f68) [O]:
- Width and height come from the decoded frames (fields +0xb / +0x13). The initial value is 360.
- frameTime is `frame.field_33` of the **last** frame iterated. [D] this is the image package's `frameDuration` in ms.
- JPEG quality is a caller value if non-null. Otherwise it comes from 0x44b128(frameCount):

| frameCount | default | `"high"` |
|---|---|---|
| ≥ 10 | 75 | 85 |
| < 10 | 90 | 93 |

- The optional "texture" filter is applied per frame [O] 0x705ab0.
- **No resize** was observed in the animation path. Frames are encoded at their decoded size [O]. Whether the editor upstream already outputs 360×360 is [U].
- Single frame (N == 1): writes `0000.jpg` and then an `IMB` file (§6.1) with side = frame width, sent as type 6 [O] 0x70454c–0x7045d8.

## 7. Cloud dependencies (none needed on the BLE path)

`activate_badge`, called at 0x6dd334:
- Builds `{"data": {"event": "activate_badge", "text": <generated devname>}}` and requests `https://s.gc.rubyoung.com` + `/s/c` [O] 0x6dd3ac–0x6dd418, 0x3bbd1c. The key/value mapping and the HTTP method are [D]/[U].
- On failure it only logs `"设备注册失败: "` [O] 0x7021fc.
- It runs **after** the BLE settings write. Nothing about the badge depends on its result [D].
- Activation is therefore **local**: the badge is "activated" by writing a non-empty `devname`. The cloud call is telemetry or registration only.

Other cloud items are unrelated to the badge protocol:
- Upload history or analytics events `upload_to_badge`.
- MD5 of history files.
- API hosts `api.gc`, `upload.gc`, `app.gc`.

## 8. Unknown / needs HCI capture

1. Notification header bytes 0, 2, 3 and 4 (the app checks only byte 1 == 0x0D and length ≥ 5). Also whether responses carry a checksum.
2. Whether the badge sends anything besides the device-info push, e.g. per-file ACK, error, or completion. The app disables notifications after the first value, so v3.2.6 never sees any.
3. What triggers the device-info push: CCCD enable alone, or a timer.
4. How firmware treats the malformed nested-quote settings JSON. Whether `bglight` or `breather` ≠ 0 do anything.
5. Semantic difference between file types 3 and 6 (same IMB format). Meaning of the constant 0x0B, the `"200ms"` string, and the `total-1` field at animation header offset 28.
6. frameTime unit. Maximum frame count or file size the badge accepts (`allspace`/`freespace` units). Meaning of `size` and `brand`.
7. Exact scan-name match rule (equals vs contains). Codec used to decode the notification text. First vs last `}`.
8. Animated-frame table name padding (padRight is derived, not confirmed).
9. Video path: `webmVp9` is rejected by the dispatcher, so videos are presumably transcoded by ffmpeg-kit into animated WebP elsewhere. Not traced.
10. Whether FBP's Android write path actually fragments or rejects packets larger than the negotiated MTU−3. Sizing keeps packets at ≤ MTU−7.

## 9. Key addresses

| Address | Role |
|---|---|
| 0x446c2c | MTU → payload size |
| 0x4464d4 | Chunker |
| 0x446714 | Packet builder |
| 0x446a10 | Checksum |
| 0x446f98 | Settings payload |
| 0x451adc | File payload wrapper |
| 0x702438 | BluetoothCharacteristic.write, withoutResponse |
| 0x702230 | Send settings |
| 0x70a2bc | Send file |
| 0x70121c | Discover |
| 0x7015a8 | Enable notify |
| 0x701bbc / 0x701c88 | Receive |
| 0x4471d8 | Device-info parse |
| 0x702058 | Auto-name / activate |
| 0x703ddc | Type dispatch |
| 0x705e10 / 0x7060dc / 0x44c3a8 | Static image → JPEG 360×360 |
| 0x44ac50 | IMB writer |
| 0x703f68 / 0x705a00 / 0x7047d4 | Animation frames → `.bin` |

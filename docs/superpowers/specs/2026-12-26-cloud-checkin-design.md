# 云上打卡（Cloud Check-in）设计方案

## 1. 目标与边界
- **核心目标**：让用户在已抵达的古刹实景照片上，上传个人照片并通过浏览器端 AI 自动人像抠图与实景合成，生成「云上打卡」明信片，支持本地下载保存并同步存到云端 PostgreSQL 数据库，在行脚册和寺庙详情中长期回看。
- **权限规则**：**仅已抵达的寺庙**可打卡（前后端双重校验，未抵达的寺庙不开放打卡上传）。
- **非目标**：
  - 不使用付费第三方视觉/生图 API，不要求用户配置 API Key；
  - 不开放公开社交广场或他人可见相册（打卡照仅账号本人可见）；
  - 不在 `/api/state` 高频心跳响应中内联完整图片二进制数据，避免拖慢 2 秒心跳。

## 2. 技术方案对比与选定
- **方案 1（已选定）：浏览器端 AI 自动抠图 + Canvas 实景合成 + 云端 PostgreSQL 存储**
  - 前端内置 `@mediapipe/tasks-vision`（本地静态托管 WASM + `selfie_segmenter.tflite` 模型，无外部 CDN 依赖），用户选择照片后在浏览器本地 1 秒内完成人像分割（含羽化边缘），叠加到寺庙实景图。
  - 提供交互式合成画布：拖拽定位、缩放大小、左右翻转、明暗/暖色调融合、边缘羽化调节、朱红印章与日期落款开关；确认后导出 `1080×720` JPEG（约 120–250 KB）既可一键下载，也可保存至云端。
  - 若浏览器不支持 WebGL/WASM 或分割失败，自动降级为柔和椭圆人像贴合模式，保证功能可用。
- **方案 2（已排除）：Gemini / Vertex AI 生成式重绘**
  - 需要自备 API Key 或升级绑卡，且每次生成存在秒级延迟与 API 成本，不符合当前免费 Starter Tier 架构。

## 3. 交互入口与流程
1. **寺庙详情弹窗（`#temple-dialog`）**：
   - 未抵达寺庙：保持原有介绍与「山河有约，静候相逢」提示，显示灰色禁用提示「抵达此寺后解锁云上打卡」。
   - 已抵达寺庙：在详情页展示「云上打卡」区块：
     - 若尚未打卡：显示「📸 云上打卡」按钮，点击打开打卡合成弹窗（`#checkin-dialog`）。
     - 若已打卡：直接展示已保存的云端打卡照、打卡日期、一键「下载打卡照」「重新拍摄/替换」「删除打卡照」。
2. **行脚册（`#album-view`）与「最近抵达」卡片**：
   - 已打卡的寺庙卡片右上角增加典雅朱红小印章角标「已打卡」，点击打开详情即可查看或更新打卡照；
   - 行脚册卡片缩略图保留寺庙实景图，避免首页首屏加载大量用户图片，或在详情页按需拉取 `/api/checkins/{templeId}`。
3. **打卡合成弹窗（`#checkin-dialog`）草图**：
   ```
   ┌─────────────────────────────────────────────┐
   │  云上打卡 · 灵隐寺                     [×]   │
   ├─────────────────────────────────────────────┤
   │  ┌───────────────────────────────────────┐  │
   │  │      [ 寺庙实景背景 + 可拖拽人像 ]      │  │
   │  │                           [巡礼印章]   │  │
   │  │  灵隐寺 · 2026.12.27                  │  │
   │  └───────────────────────────────────────┘  │
   │  [选择人物照片]  自动抠图中 / 已抠图（支持原图） │
   │  大小 [━━●━━]  亮度 [━━●━━]  暖色 [━━●━━]   │
   │  [⇄ 左右翻转]  [✓ 印章落款]  [重置位置]      │
   │  [ ⬇ 下载本地 ]        [ ☁ 保存到云端打卡册 ] │
   └─────────────────────────────────────────────┘
   ```

## 4. 数据库与后端接口设计
1. **新增 PostgreSQL 迁移**：`sql/migrations/<YYYYMMDDHHMMSS>_checkins.sql`
   - 表 `checkins`：
     - `user_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE`
     - `temple_id TEXT NOT NULL`
     - `image_b64 TEXT NOT NULL`（服务端校验有效 JPEG/PNG 且原图不超过 2 MB）
     - `updated_at TEXT NOT NULL`
     - `PRIMARY KEY (user_id, temple_id)`
   - 启用 RLS（`ALTER TABLE checkins ENABLE ROW LEVEL SECURITY;`），零客户端匿名/认证授权，仅后端 `service_role` 读写。
   - 本地 SQLite 回退模式同步在 `Repo.init()` 中创建对应 `checkin` 表。
2. **后端 API（均复用登录态校验与 POST 同源 CSRF 校验）**：
   - `GET /api/state`：仅新增轻量字段 `checkinIds: ["yonghe", ...]`（不含图片本体，保证心跳包体积不变）。
   - `GET /api/checkins/{templeId}`：返回当前账号该寺庙的 `image/jpeg` 二进制图片（`404` 若尚未打卡），直接供 `<img src="/api/checkins/{templeId}?v=...">` 加载，免去前端再解码 Base64。
   - `POST /api/checkins/{templeId}`：
     - 校验 `templeId` 存在且**在当前用户已抵达列表 `visitedIds()` 中**（否则返回 `403 仅抵达此寺后方可云上打卡`）；
     - 校验请求体为合法 JPEG/PNG 且大小 ≤ 2 MB；
     - 持久化到 `checkins`（同一寺庙重复打卡自动覆盖更新），并返回最新 `state`（含更新后的 `checkinIds`）。
   - `POST /api/checkins/{templeId}/delete`：删除当前账号该寺庙打卡照并返回最新 `state`。
   - 账号「重新开始行脚（reset）」时同步清空 `checkins`。

## 5. 前端托管与安全细节
- 将 `@mediapipe/tasks-vision` 精简后的 JS/WASM 与 `selfie_segmenter.tflite`（约 5 MB）静态存放到 `frontend/vendor/mediapipe/`，并在 [dev-server.mjs](file:///home/antigravity/temple-walk/frontend/dev-server.mjs) 中按白名单映射正确 MIME（`.js`、`.wasm`、`.tflite`）。
- 仅在 [dev-server.mjs](file:///home/antigravity/temple-walk/frontend/dev-server.mjs) 的 CSP 中补充 WASM 运行所需最小权限：`script-src 'self' 'wasm-unsafe-eval'` 与 `img-src 'self' data: blob:`，保持 `connect-src 'self'` 零外链。
- 抠图细节优化：使用 MediaPipe 置信度蒙版做羽化柔边（soft alpha），叠加背景色温分析与轻微底部接触阴影，使人像融入古刹实景更自然。

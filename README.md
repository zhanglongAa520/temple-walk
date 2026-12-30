# 云上巡礼 · Temple Walk

> 从你所在的城市出发，循着一声木鱼，访遍 72 处山河古刹。

[![License: MIT](https://img.shields.io/badge/License-MIT-a13f30.svg)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21-52634b.svg)](https://adoptium.net/)
[![Node.js 22](https://img.shields.io/badge/Node.js-22-52634b.svg)](https://nodejs.org/)
[![Live Demo](https://img.shields.io/badge/Live-yunshang--xunli.cloud.run-ad9160.svg)](https://yunshang-xunli.cloud.run)

**线上体验**：<https://yunshang-xunli.cloud.run>

**云上巡礼（Temple Walk）** 是一款纸色、水墨与朱红风格的古刹行脚网页应用。用户注册后可任选出发城市，沿着动态规划的路线步行走访全国 72 处精选佛教寺院、藏地古刹、石窟与造像遗产，支持 3D 木鱼定时/手动敲击、浏览器本地 AI 实景「云上打卡」、置顶进度小窗以及云端 PostgreSQL 持久化。

---

## 核心功能

- **多账号行脚与动态路线**：每位用户独立保存出发城市、身高体重、三档行脚速度、步数里程、已访古刹与声音偏好；页面或置顶小窗可见时自动按真实时间推进，支持多标签页防加速、手动补登步数、步数截图 OCR 识别以及 Apple 健康（XML / ZIP / CSV）导入。
- **3D 离线木鱼 & 山间清音**：
  - 本地 WebGL / 2D 软渲染 3D 木鱼，带木纹、雕花、光影与敲击动画；
  - 默认 **每 10 秒自动敲击一次**，支持自由修改间隔秒数（`1`–`3600` 秒）、独立开关以及随时手动敲击（手动敲击会重置倒计时）；
  - 木鱼声默认开启（需任意点击或按键解锁浏览器音频），另附古琴/古筝五声音阶实时合成的「山间清音」，不依赖外部音频资源。
- **云上打卡（浏览器本地 AI 抠图 + 云端留存）**：
  - **仅已抵达的寺庙解锁**（前后端双重校验）；
  - 站内离线集成 MediaPipe Selfie Segmenter（零外链、免 API Key、人像隐私不出本地），上传个人照片后自动抠出人像并做边缘羽化与底图色调自适应；
  - 支持画布拖拽定位、滚轮/滑块缩放、亮度与暖色调微调、左右翻转、切换原图/抠图、开关「云上巡礼」朱红印章与日期落款；
  - 支持一键下载 `1080×720` JPEG 打卡照到本地，并同步保存到云端数据库，在行脚册卡片上展示「已打卡」朱红角标。
- **水墨巡礼地图与置顶小窗**：34 个省级行政区本地矢量地图，支持缩放、拖拽、省份/城市标注切换与悬停预览；桌面端 Chrome / Edge 支持跨软件置顶的文档画中画（Document Picture-in-Picture）进度小窗。
- **双模式持久化存储**：
  - **云端模式（推荐）**：接入 Google Cloud **Firebase SQL Connect（PostgreSQL）**，重启、缩容或重新部署均不丢数据，全部 6 张业务表均启用 RLS（行级安全）。
  - **本地模式**：未配置 `FIREBASE_SQL_*` 时自动回退为本地 SQLite 单文件存储（`XUNLI_DATA_DIR`）。

---

## 快速运行

### 方式一：Docker 单容器一键运行（推荐）

需要 Docker。构建阶段会自动下载 `sqlite-jdbc` 并完成 Java 21 编译与 Node 22 前端合并：

```bash
docker build -t temple-walk .
docker run --rm -p 8080:8080 \
  -e FRONTEND_ORIGINS=http://localhost:8080 \
  -e COOKIE_SECURE=false \
  temple-walk
```

打开 <http://localhost:8080> 即可访问，健康检查接口为 `GET /api/health`。

### 方式二：本地源码运行

需要 **JDK 21+**、**Node.js 22+**。

```bash
# 1. 下载 sqlite-jdbc 到 lib/（如本地尚未下载）
curl -fSL https://github.com/xerial/sqlite-jdbc/releases/download/3.46.1.3/sqlite-jdbc-3.46.1.3.jar \
  -o lib/sqlite-jdbc-3.46.1.3.jar

# 2. 编译 Java 后端
./build.sh

# 3. 启动服务（单入口同时拉起后端与前端代理）
HOST=127.0.0.1 PORT=8080 FRONTEND_ORIGINS=http://127.0.0.1:8080 COOKIE_SECURE=false ./docker-entrypoint.sh
```

打开 <http://127.0.0.1:8080> 即可体验。

---

## 环境变量说明

| 变量 | 默认值 | 说明 |
|---|---|---|
| `HOST` | `0.0.0.0` | 前端服务监听地址 |
| `PORT` | `8080` | 对外服务端口（Cloud Run 自动注入） |
| `BACKEND_HOST` | `127.0.0.1` | 内部 Java 后端监听地址 |
| `BACKEND_PORT` | `8081` | 内部 Java 后端端口（当 `PORT=8081` 时自动避让为 `8082`） |
| `FRONTEND_ORIGINS` | `auto` | 允许写请求的 Origin 白名单；`auto` 模式下按 `X-Forwarded-Proto` / `X-Forwarded-Host` 动态校验精确同源 |
| `COOKIE_SECURE` | `true` | HTTPS 部署为 `true`，本地纯 HTTP 调试设为 `false` |
| `XUNLI_DATA_DIR` | `./data/web` | 本地 SQLite 回退模式的数据目录 |
| `XUNLI_ZONE` | `Asia/Shanghai` | 后端日期与时辰计算时区 |
| `FIREBASE_SQL_PROJECT` | *(未设置)* | Firebase SQL Connect 所在 GCP 项目 ID（设置后自动启用 PostgreSQL 持久化） |
| `FIREBASE_SQL_LOCATION` | *(未设置)* | Firebase SQL Connect 区域（如 `us-west2`） |
| `FIREBASE_SQL_SERVICE` | *(未设置)* | Firebase SQL Connect 服务名（如 `temple-walk`） |

---

## 云端部署（Google Cloud Run + Firebase SQL）

1. **数据库迁移**：`sql/migrations/` 包含完整的 PostgreSQL 建表脚本（`accounts`、`sessions`、`visits`、`walk_days`、`user_kv`、`user_activity`、`checkins`，全部启用 RLS），可通过 Firebase SQL Connect 直接应用：
   ```bash
   gcloud alpha firebase sql services create temple-walk \
     --project="<PROJECT_ID>" --location="<REGION>" \
     --sql-source-dir=sql/ --quiet
   ```
2. **Cloud Run 部署**：
   - 标准 GCP 项目可直接基于根目录 `Dockerfile` 部署，并注入 `FIREBASE_SQL_PROJECT`、`FIREBASE_SQL_LOCATION`、`FIREBASE_SQL_SERVICE`；
   - Google Cloud Starter Tier（免费无构建模式）可在本地预编译 `out/` 并配合 `start-cloudrun.sh` / `Procfile` 通过 `--no-build --base-image=java21 --run-upload` 部署。

---

## 安全设计

- **口令与会话**：密码使用 `PBKDF2WithHmacSHA256`（600,000 次迭代 + 16 字节随机盐）存储，恒定时间比对防时序侧信道；会话令牌以 SHA-256 哈希保存，Cookie 强制 `HttpOnly`、`SameSite=Lax` 与 `Secure`（HTTPS）。
- **防凭据地址栏泄漏**：登录表单显式使用 `method="post"` 且按钮在前端脚本绑定拦截器前禁用；前端与服务端均自动拦截并重定向剥离携带 `username`/`password` 参数的 URL。
- **同源与权限校验**：所有写接口校验可信 `Origin`；「云上打卡」在服务端校验目标寺庙属于当前账号已抵达集合（否则返回 `403`）并校验图片格式与 2 MB 上限；PostgreSQL 全表启用 RLS，仅服务端 OAuth 身份可访问。

---

## 项目结构

```text
temple-walk/
├── Dockerfile                  # 单容器多阶段构建（JDK 21 + Node 22）
├── docker-entrypoint.sh        # 单容器启动入口（Java 后端 + Node 前端代理）
├── start-cloudrun.sh           # Cloud Run 无构建模式启动包装脚本
├── build.sh                    # Java 21 编译脚本
├── sql/migrations/             # Firebase SQL Connect (PostgreSQL) 建表迁移
├── src/main/java/com/yunshang/xunli/
│   ├── core/                   # 行脚进度、速度、路线与时辰计算
│   ├── data/                   # 72 处古刹与城市静态资料
│   ├── db/                     # Repo 持久层（PostgreSQL / SQLite 双模式）与 FirebaseSqlClient
│   ├── art/ & input/           # 无头水墨渲染、步数截图识别与健康数据导入
│   └── web/                    # HTTP 服务、AuthStore 与多用户运行时
└── frontend/
    ├── index.html, styles.css  # 页面结构与纸墨朱红视觉样式
    ├── app.js, helpers.js      # 主交互、心跳同步与木鱼定时控制
    ├── checkin.js              # 浏览器本地 AI 抠图与云上打卡合成画布
    ├── woodblock3d.js, audio.js# 3D 木鱼与浏览器实时音频合成
    ├── journey-map.js, provinces.js # 巡礼矢量地图与省界数据
    ├── photos/                 # 72 处古刹本地实景摄影与署名说明
    ├── vendor/mediapipe/       # 离线 MediaPipe Selfie Segmenter WASM 与模型
    └── dev-server.mjs          # 静态资源托管与 /api 反向代理
```

---

## 开源许可与第三方素材声明

- **本项目源代码**：采用 [MIT License](LICENSE) 开源。
- **寺庙实景摄影**（`frontend/photos/*.jpg`）：源自 Wikimedia Commons，各图片分别遵循其原作者指定的 CC BY、CC BY-SA、CC0 或公有领域许可，不以 MIT 协议重新授权；完整作者、原图地址与许可链接详见 [`frontend/photos/README.md`](frontend/photos/README.md) 与 [`frontend/temple-photos.js`](frontend/temple-photos.js)。
- **MediaPipe Tasks Vision**（`frontend/vendor/mediapipe/`）：Copyright Google LLC，遵循 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)。
- **中国省界矢量底图**（`frontend/provinces.js`）：衍生自阿里云 DataV.GeoAtlas 公开行政区划边界数据。
- **SLF4J**（`lib/slf4j-*.jar`）：遵循 MIT License。

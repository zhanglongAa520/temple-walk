# Cloud Check-in (云上打卡) Implementation Plan

> **For agentic workers:** Implementing inline per user's direct "执行" approval.

**Goal:** Add a visited-temple-only Cloud Check-in feature where users upload a portrait photo, cut out the person in-browser via bundled MediaPipe Selfie Segmenter, adjust/blend on top of the temple's scenic photo with seal/date stamp, download locally, and persist to PostgreSQL (Firebase SQL Connect).

**Architecture:** Browser-local `@mediapipe/tasks-vision` WASM + `selfie_segmenter.tflite` served from `frontend/vendor/mediapipe/` via `dev-server.mjs` with minimal `'wasm-unsafe-eval'` CSP. Composite exports `1080x720` JPEG (<= 2 MB) to Java backend endpoints (`GET /api/checkins/{id}`, `POST /api/checkins/{id}`, `POST /api/checkins/{id}/delete`) backed by a new RLS-enabled `checkins` PostgreSQL table (and SQLite fallback). `/api/state` carries only lightweight `checkinIds`.

**Tech Stack:** Java 21 (`WebServer`, `Repo`, `UserJourney`, `FirebaseSqlClient`), PostgreSQL via Firebase SQL Connect (`sql/migrations/`), Vanilla ES Modules (`frontend/checkin.js`, `frontend/app.js`, `frontend/dev-server.mjs`), MediaPipe Tasks Vision (`@mediapipe/tasks-vision` + `selfie_segmenter.tflite`).

**Spec:** `docs/superpowers/specs/2026-12-26-cloud-checkin-design.md`

## Global Constraints
- Only visited temples (`visitedIds().contains(templeId)`) may be checked in; enforced on both UI and server (`403`).
- Zero external CDN calls at runtime; all MediaPipe JS/WASM/model assets hosted under `/vendor/mediapipe/`.
- `/api/state` must remain lightweight (`checkinIds: List<String>`, never inline image bytes).
- PostgreSQL `checkins` table must enable RLS with zero client grants/policies (backend-only `service_role`).
- Uploaded check-in image must be valid JPEG/PNG and <= 2 MB; reset journey clears check-ins.

## Review Focus
1. Unvisited temple check-in attempt via direct POST -> must return HTTP 403 and not persist.
2. Oversized (> 2 MB) or non-image payload to `POST /api/checkins/{id}` -> must return HTTP 400/413.
3. Re-checking in to the same temple -> must upsert cleanly without duplicate errors and refresh UI image cache-buster.
4. MediaPipe WASM load failure or unsupported WebGL -> must fall back gracefully to soft-elliptical portrait cutout so feature stays usable.
5. Journey reset (`POST /api/journey/reset`) -> must also delete persisted check-ins and clear `checkinIds`.

---

### Task 1: Bundle MediaPipe Offline Assets & Static Serving
- **Files:** `frontend/vendor/mediapipe/*`, `frontend/dev-server.mjs`
- Fetch `@mediapipe/tasks-vision` `vision_bundle.mjs` + `wasm/vision_wasm_internal.{js,wasm}` + `wasm/vision_wasm_nosimd_internal.{js,wasm}` + `selfie_segmenter.tflite`.
- Serve `/vendor/mediapipe/...` in `frontend/dev-server.mjs` with explicit allowlist & correct MIME types; update CSP to allow `'wasm-unsafe-eval'` in `script-src` and `blob:` in `img-src`.

### Task 2: PostgreSQL Migration & Backend Persistence + APIs
- **Files:** `sql/migrations/<TS>_checkins.sql`, `src/main/java/com/yunshang/xunli/db/Repo.java`, `src/main/java/com/yunshang/xunli/web/UserJourney.java`, `src/main/java/com/yunshang/xunli/web/WebServer.java`
- Create `checkins` table with `(user_id, temple_id)` PK, FK to `accounts(id) ON DELETE CASCADE`, `image_b64 TEXT NOT NULL`, `updated_at TEXT NOT NULL`, `ENABLE ROW LEVEL SECURITY`. Apply via `gcloud alpha firebase sql services update` and verify lints.
- Extend `Repo` (both PostgreSQL & SQLite) with `checkinIds()`, `getCheckin(templeId)`, `saveCheckin(templeId, bytes)`, `deleteCheckin(templeId)`, and clear check-ins in `clearProgress()` / `clearAll()`.
- Include `checkinIds` in `UserJourney.state()`.
- Add `GET /api/checkins/{id}`, `POST /api/checkins/{id}`, `POST /api/checkins/{id}/delete` in `WebServer.java` with visited-temple check (`403`), ImageIO format validation, and 2 MB cap.

### Task 3: Frontend Check-in Compositing Studio & UI Integration
- **Files:** `frontend/checkin.js` (new), `frontend/index.html`, `frontend/styles.css`, `frontend/app.js`
- Create `frontend/checkin.js`: lazy-loads MediaPipe `ImageSegmenter` (`selfie_segmenter.tflite`, `outputConfidenceMasks: true`) with soft-edge alpha feathering and automatic fallback if unavailable; interactive drag/scale/flip/brightness/warmth/feather/seal-stamp canvas compositing on `1080×720` export buffer; local JPEG download + cloud save callback.
- Update `frontend/index.html`, `frontend/styles.css`, `frontend/app.js`:
  - Temple detail dialog (`#temple-dialog`): show locked notice for unvisited temples, or check-in preview/actions ("云上打卡" / "重新打卡" / "下载" / "删除") for visited temples.
  - Album cards (`#album-grid`): display crimson "已打卡" badge on temples in `state.checkinIds`.
  - Check-in studio modal (`#checkin-dialog`): full interactive editor matching ink-and-paper theme on desktop and mobile.

### Task 4: Verification, Deployment & Live Persistence Check
- Compile Java (`./build.sh`), check JS syntax (`npm run check` + `node --check frontend/checkin.js`), smoke-test locally (including 403 unvisited check, 200 visited save/get/delete, reset cleanup).
- Deploy to Cloud Run (`temple-walk`, `us-west2`, Starter Tier) and verify live endpoints + PostgreSQL persistence on `https://yunshang-xunli.cloud.run`.

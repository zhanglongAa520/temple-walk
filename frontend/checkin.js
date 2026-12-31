import { templePhotoURL } from './temple-photos.js';

const EXPORT_W = 1080;
const EXPORT_H = 720;
const MAX_PORTRAIT_DIM = 1400;
const SEGMENTER_TIMEOUT_MS = 12000;

let segmenterPromise = null;

function withTimeout(promise, ms, message) {
  let timer;
  return Promise.race([
    promise,
    new Promise((_, reject) => { timer = setTimeout(() => reject(new Error(message)), ms); }),
  ]).finally(() => clearTimeout(timer));
}

async function getSegmenter() {
  if (segmenterPromise) return segmenterPromise;
  segmenterPromise = (async () => {
    const vision = await withTimeout(
      import('/vendor/mediapipe/vision_bundle.mjs'),
      SEGMENTER_TIMEOUT_MS,
      'AI 视觉模块加载超时'
    );
    const fileset = await vision.FilesetResolver.forVisionTasks('/vendor/mediapipe/wasm');
    const modelAssetPath = '/vendor/mediapipe/selfie_segmenter.tflite';
    try {
      return await withTimeout(vision.ImageSegmenter.createFromOptions(fileset, {
        baseOptions: { modelAssetPath, delegate: 'GPU' },
        runningMode: 'IMAGE',
        outputCategoryMask: false,
        outputConfidenceMasks: true,
      }), SEGMENTER_TIMEOUT_MS, 'GPU 抠图模型初始化超时');
    } catch {
      return await withTimeout(vision.ImageSegmenter.createFromOptions(fileset, {
        baseOptions: { modelAssetPath, delegate: 'CPU' },
        runningMode: 'IMAGE',
        outputCategoryMask: false,
        outputConfidenceMasks: true,
      }), SEGMENTER_TIMEOUT_MS, 'CPU 抠图模型初始化超时');
    }
  })().catch(error => {
    segmenterPromise = null;
    throw error;
  });
  return segmenterPromise;
}

function loadImage(src) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('图片加载失败'));
    img.src = src;
  });
}

function resizeToCanvas(img, maxDim) {
  const scale = Math.min(1, maxDim / Math.max(img.naturalWidth || img.width, img.naturalHeight || img.height));
  const width = Math.max(1, Math.round((img.naturalWidth || img.width) * scale));
  const height = Math.max(1, Math.round((img.naturalHeight || img.height) * scale));
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d');
  ctx.drawImage(img, 0, 0, width, height);
  return canvas;
}

function softEllipseCutout(sourceCanvas) {
  const { width, height } = sourceCanvas;
  const out = document.createElement('canvas');
  out.width = width;
  out.height = height;
  const ctx = out.getContext('2d');
  ctx.drawImage(sourceCanvas, 0, 0);
  const mask = document.createElement('canvas');
  mask.width = width;
  mask.height = height;
  const mctx = mask.getContext('2d');
  const cx = width / 2, cy = height * 0.48;
  const rx = width * 0.44, ry = height * 0.48;
  mctx.save();
  mctx.translate(cx, cy);
  mctx.scale(rx, ry);
  const grad = mctx.createRadialGradient(0, 0, 0.55, 0, 0, 1);
  grad.addColorStop(0, 'rgba(255,255,255,1)');
  grad.addColorStop(0.82, 'rgba(255,255,255,0.92)');
  grad.addColorStop(1, 'rgba(255,255,255,0)');
  mctx.fillStyle = grad;
  mctx.fillRect(-1, -1, 2, 2);
  mctx.restore();
  ctx.globalCompositeOperation = 'destination-in';
  ctx.drawImage(mask, 0, 0);
  ctx.globalCompositeOperation = 'source-over';
  return { canvas: out, bounds: { x: 0, y: 0, w: width, h: height } };
}

function buildCutoutFromMask(sourceCanvas, floatMask, maskW, maskH) {
  const { width, height } = sourceCanvas;
  const maskCanvas = document.createElement('canvas');
  maskCanvas.width = maskW;
  maskCanvas.height = maskH;
  const mctx = maskCanvas.getContext('2d');
  const maskImg = mctx.createImageData(maskW, maskH);
  const data = maskImg.data;
  let minX = maskW, minY = maskH, maxX = -1, maxY = -1;

  for (let y = 0; y < maskH; y++) {
    for (let x = 0; x < maskW; x++) {
      const idx = y * maskW + x;
      const p = floatMask[idx];
      // Smoothstep around person boundary to reduce jagged halos while keeping hair natural.
      const t = Math.max(0, Math.min(1, (p - 0.24) / 0.54));
      const alpha = Math.round(t * t * (3 - 2 * t) * 255);
      const off = idx * 4;
      data[off] = 255;
      data[off + 1] = 255;
      data[off + 2] = 255;
      data[off + 3] = alpha;
      if (alpha > 90) {
        if (x < minX) minX = x;
        if (x > maxX) maxX = x;
        if (y < minY) minY = y;
        if (y > maxY) maxY = y;
      }
    }
  }
  mctx.putImageData(maskImg, 0, 0);

  if (maxX < minX || maxY < minY) {
    return null;
  }

  const out = document.createElement('canvas');
  out.width = width;
  out.height = height;
  const ctx = out.getContext('2d');
  ctx.drawImage(sourceCanvas, 0, 0);

  const softMask = document.createElement('canvas');
  softMask.width = width;
  softMask.height = height;
  const sctx = softMask.getContext('2d');
  sctx.filter = `blur(${Math.max(1.2, Math.min(3, width / 420)).toFixed(1)}px)`;
  sctx.drawImage(maskCanvas, 0, 0, width, height);

  ctx.globalCompositeOperation = 'destination-in';
  ctx.drawImage(softMask, 0, 0);
  ctx.globalCompositeOperation = 'source-over';

  const padX = Math.round(width * 0.02);
  const padY = Math.round(height * 0.02);
  const bx = Math.max(0, Math.floor((minX / maskW) * width) - padX);
  const by = Math.max(0, Math.floor((minY / maskH) * height) - padY);
  const ex = Math.min(width, Math.ceil(((maxX + 1) / maskW) * width) + padX);
  const ey = Math.min(height, Math.ceil(((maxY + 1) / maskH) * height) + padY);
  const bw = Math.max(1, ex - bx);
  const bh = Math.max(1, ey - by);

  const cropped = document.createElement('canvas');
  cropped.width = bw;
  cropped.height = bh;
  cropped.getContext('2d').drawImage(out, bx, by, bw, bh, 0, 0, bw, bh);
  return { canvas: cropped, bounds: { x: bx, y: by, w: bw, h: bh } };
}

function estimateBackgroundTone(bgImage) {
  try {
    const sample = document.createElement('canvas');
    sample.width = 48;
    sample.height = 32;
    const ctx = sample.getContext('2d');
    ctx.drawImage(bgImage, 0, 0, 48, 32);
    const { data } = ctx.getImageData(0, 0, 48, 32);
    let r = 0, g = 0, b = 0, count = data.length / 4;
    for (let i = 0; i < data.length; i += 4) {
      r += data[i];
      g += data[i + 1];
      b += data[i + 2];
    }
    r /= count; g /= count; b /= count;
    const luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
    const warmth = Math.max(0, Math.min(0.28, (r - b) / 255 * 0.45));
    const brightness = Math.max(0.84, Math.min(1.12, 0.78 + luma * 0.42));
    return { brightness, warmth };
  } catch {
    return { brightness: 1, warmth: 0.08 };
  }
}

function drawCover(ctx, image, width, height) {
  const iw = image.naturalWidth || image.width;
  const ih = image.naturalHeight || image.height;
  const scale = Math.max(width / iw, height / ih);
  const dw = iw * scale;
  const dh = ih * scale;
  ctx.drawImage(image, (width - dw) / 2, (height - dh) / 2, dw, dh);
}

function drawStamp(ctx, temple, width, height) {
  const grad = ctx.createLinearGradient(0, height * 0.68, 0, height);
  grad.addColorStop(0, 'rgba(26, 28, 24, 0)');
  grad.addColorStop(1, 'rgba(22, 24, 20, 0.58)');
  ctx.fillStyle = grad;
  ctx.fillRect(0, height * 0.68, width, height * 0.32);

  const padX = Math.round(width * 0.042);
  const padY = Math.round(height * 0.048);
  const now = new Date();
  const dateText = `${now.getFullYear()}.${String(now.getMonth() + 1).padStart(2, '0')}.${String(now.getDate()).padStart(2, '0')}`;

  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.45)';
  ctx.shadowBlur = 8;
  ctx.fillStyle = '#faf6ec';
  ctx.font = `400 ${Math.round(height * 0.056)}px "Songti SC","STSong","Noto Serif SC",serif`;
  ctx.fillText(temple.name, padX, height - padY - Math.round(height * 0.042));
  ctx.fillStyle = 'rgba(250, 246, 236, 0.86)';
  ctx.font = `400 ${Math.round(height * 0.026)}px "PingFang SC","Microsoft YaHei",system-ui,sans-serif`;
  ctx.fillText(`${temple.province} · ${temple.city}   ${dateText} · 云上巡礼`, padX, height - padY);
  ctx.restore();

  // Vermilion seal in bottom-right corner matching site aesthetic.
  const sealW = Math.round(height * 0.092);
  const sealH = Math.round(height * 0.104);
  const sx = width - padX - sealW;
  const sy = height - padY - sealH + 6;
  ctx.save();
  ctx.translate(sx + sealW / 2, sy + sealH / 2);
  ctx.rotate(-0.05);
  ctx.fillStyle = 'rgba(161, 63, 48, 0.92)';
  ctx.fillRect(-sealW / 2, -sealH / 2, sealW, sealH);
  ctx.strokeStyle = 'rgba(249, 237, 219, 0.85)';
  ctx.lineWidth = 2;
  ctx.strokeRect(-sealW / 2 + 4, -sealH / 2 + 4, sealW - 8, sealH - 8);
  ctx.fillStyle = '#faf2e4';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.font = `400 ${Math.round(sealH * 0.34)}px "Songti SC","STSong","Noto Serif SC",serif`;
  ctx.fillText('云上', 0, -sealH * 0.18);
  ctx.fillText('巡礼', 0, sealH * 0.2);
  ctx.restore();
}

export function createCheckinStudio({ onSave }) {
  const dialog = document.getElementById('checkin-dialog');
  const canvas = document.getElementById('checkin-canvas');
  const ctx = canvas.getContext('2d');
  const fileInput = document.getElementById('checkin-file');
  const titleEl = document.getElementById('checkin-title');
  const statusEl = document.getElementById('checkin-status');
  const errorEl = document.getElementById('checkin-error');
  const scaleInput = document.getElementById('checkin-scale');
  const brightnessInput = document.getElementById('checkin-brightness');
  const warmthInput = document.getElementById('checkin-warmth');
  const modeToggle = document.getElementById('checkin-mode-toggle');
  const flipBtn = document.getElementById('checkin-flip');
  const stampBtn = document.getElementById('checkin-stamp');
  const resetBtn = document.getElementById('checkin-reset');
  const downloadBtn = document.getElementById('checkin-download');
  const saveBtn = document.getElementById('checkin-save');

  let temple = null;
  let bgImage = null;
  let rawPortraitCanvas = null;
  let aiCutoutCanvas = null;
  let fallbackCutoutCanvas = null;
  let useCutout = true;
  let flipX = false;
  let showStamp = true;
  let posX = 0.5;
  let posY = 0.99;
  let scale = 0.66;
  let brightness = 1.0;
  let warmth = 0.08;
  let dragging = false;
  let dragStartX = 0, dragStartY = 0, origPosX = 0.5, origPosY = 0.99;
  let readingFile = false;
  let saving = false;
  let fileSeq = 0;
  let userAdjusted = false;

  function activePortrait() {
    if (useCutout && aiCutoutCanvas) return aiCutoutCanvas;
    if (useCutout && fallbackCutoutCanvas) return fallbackCutoutCanvas;
    return rawPortraitCanvas;
  }

  function updateButtons() {
    const hasPortrait = Boolean(activePortrait());
    downloadBtn.disabled = !bgImage || !hasPortrait || readingFile || saving;
    saveBtn.disabled = !bgImage || !hasPortrait || readingFile || saving;
    modeToggle.disabled = !rawPortraitCanvas || readingFile;
    modeToggle.textContent = useCutout ? (aiCutoutCanvas ? 'AI 抠图 · 切原图' : '柔边抠图 · 切原图') : '原图 · 切抠图';
    modeToggle.setAttribute('aria-pressed', String(useCutout));
    stampBtn.textContent = showStamp ? '印章落款 · 开' : '印章落款 · 关';
    stampBtn.setAttribute('aria-pressed', String(showStamp));
    flipBtn.setAttribute('aria-pressed', String(flipX));
  }

  function render() {
    ctx.clearRect(0, 0, EXPORT_W, EXPORT_H);
    if (bgImage) {
      drawCover(ctx, bgImage, EXPORT_W, EXPORT_H);
    } else {
      ctx.fillStyle = '#e4e2d5';
      ctx.fillRect(0, 0, EXPORT_W, EXPORT_H);
    }

    const portrait = activePortrait();
    if (portrait) {
      const targetH = EXPORT_H * scale;
      const targetW = targetH * (portrait.width / portrait.height);
      const drawX = posX * EXPORT_W;
      const drawBottomY = posY * EXPORT_H;

      // Subtle grounding shadow behind the subject.
      ctx.save();
      const shadowY = Math.min(EXPORT_H - 8, drawBottomY - targetH * 0.04);
      const shadowGrad = ctx.createRadialGradient(drawX, shadowY, targetW * 0.08, drawX, shadowY, targetW * 0.42);
      shadowGrad.addColorStop(0, 'rgba(20, 18, 15, 0.34)');
      shadowGrad.addColorStop(1, 'rgba(20, 18, 15, 0)');
      ctx.fillStyle = shadowGrad;
      ctx.beginPath();
      ctx.ellipse(drawX, shadowY, targetW * 0.42, targetH * 0.075, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      ctx.save();
      ctx.translate(drawX, drawBottomY - targetH / 2);
      if (flipX) ctx.scale(-1, 1);
      const contrast = 0.96 + (brightness - 1) * 0.15;
      const saturate = 0.95 + warmth * 0.25;
      ctx.filter = `brightness(${brightness.toFixed(2)}) contrast(${contrast.toFixed(2)}) sepia(${warmth.toFixed(2)}) saturate(${saturate.toFixed(2)})`;
      ctx.drawImage(portrait, -targetW / 2, -targetH / 2, targetW, targetH);
      ctx.restore();
    } else {
      ctx.save();
      ctx.fillStyle = 'rgba(26, 30, 24, 0.34)';
      ctx.fillRect(0, 0, EXPORT_W, EXPORT_H);
      ctx.fillStyle = '#faf6ec';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.font = '400 32px "Songti SC","STSong","Noto Serif SC",serif';
      ctx.fillText('上传一张个人照片，留影此间山水', EXPORT_W / 2, EXPORT_H / 2 - 14);
      ctx.font = '400 18px "PingFang SC","Microsoft YaHei",system-ui,sans-serif';
      ctx.fillStyle = 'rgba(250, 246, 236, 0.85)';
      ctx.fillText('浏览器本地 AI 自动抠图，支持拖拽定位与色调融合', EXPORT_W / 2, EXPORT_H / 2 + 28);
      ctx.restore();
    }

    if (showStamp && temple) {
      drawStamp(ctx, temple, EXPORT_W, EXPORT_H);
    }
  }

  function resetTransform(tone) {
    posX = 0.5;
    posY = 1.0;
    scale = 0.68;
    flipX = false;
    if (tone) {
      brightness = Number(tone.brightness.toFixed(2));
      warmth = Number(tone.warmth.toFixed(2));
    } else {
      brightness = 1.0;
      warmth = 0.08;
    }
    scaleInput.value = String(scale);
    brightnessInput.value = String(brightness);
    warmthInput.value = String(warmth);
    render();
    updateButtons();
  }

  async function runAiCutout(seq, portraitCanvas) {
    try {
      const segmenter = await getSegmenter();
      if (seq !== fileSeq) return;
      const result = segmenter.segment(portraitCanvas);
      try {
        const masks = result.confidenceMasks;
        if (masks && masks.length > 0) {
          const mask = masks.length > 1 ? masks[1] : masks[0];
          const cutout = buildCutoutFromMask(portraitCanvas, mask.getAsFloat32Array(), mask.width, mask.height);
          if (seq !== fileSeq) return;
          if (cutout) {
            aiCutoutCanvas = cutout.canvas;
            statusEl.textContent = 'AI 精准抠图完成：可直接在画布上拖动人像、滚轮缩放或微调光影。';
          } else {
            statusEl.textContent = '未检测到明显人像主体，已保留柔边人像模式（可直接下载或保存）。';
          }
        } else if (seq === fileSeq) {
          statusEl.textContent = '已使用柔边人像模式，可直接拖动、下载或保存到云端。';
        }
      } finally {
        result.close();
      }
    } catch (segErr) {
      if (seq !== fileSeq) return;
      console.warn('MediaPipe segmentation fallback:', segErr);
      statusEl.textContent = 'AI 抠图加载较慢或浏览器不支持，当前已使用柔边人像模式（可直接下载或保存）。';
    }
    if (seq === fileSeq) {
      if (!userAdjusted) {
        const tone = bgImage ? estimateBackgroundTone(bgImage) : null;
        resetTransform(tone);
      } else {
        updateButtons();
        render();
      }
    }
  }

  async function handleFile(file) {
    if (!file) return;
    if (file.size > 20 * 1024 * 1024) {
      errorEl.textContent = '所选照片超过 20 MB，请选择更小的图片。';
      return;
    }
    const seq = ++fileSeq;
    errorEl.textContent = '';
    readingFile = true;
    userAdjusted = false;
    statusEl.textContent = '正在读取照片…';
    updateButtons();

    const objectURL = URL.createObjectURL(file);
    try {
      const img = await loadImage(objectURL);
      if (seq !== fileSeq) return;
      rawPortraitCanvas = resizeToCanvas(img, MAX_PORTRAIT_DIM);
      aiCutoutCanvas = null;
      fallbackCutoutCanvas = softEllipseCutout(rawPortraitCanvas).canvas;
      useCutout = true;
      readingFile = false;
      const tone = bgImage ? estimateBackgroundTone(bgImage) : null;
      resetTransform(tone);
      statusEl.textContent = '已生成柔边预览（现在即可拖动、下载或保存），正在后台进行 AI 精准抠图…';
      runAiCutout(seq, rawPortraitCanvas);
    } catch (err) {
      if (seq !== fileSeq) return;
      readingFile = false;
      errorEl.textContent = err.message || '无法读取所选照片，请换一张 PNG 或 JPG 照片。';
      statusEl.textContent = '请选择一张清晰的半身或全身人物照片。';
      updateButtons();
      render();
    } finally {
      URL.revokeObjectURL(objectURL);
    }
  }

  function exportBlob() {
    return new Promise((resolve, reject) => {
      render();
      canvas.toBlob(blob => {
        if (blob) resolve(blob);
        else reject(new Error('导出打卡照失败，请重试。'));
      }, 'image/jpeg', 0.86);
    });
  }

  fileInput.addEventListener('change', () => {
    const file = fileInput.files?.[0];
    if (file) handleFile(file);
  });

  scaleInput.addEventListener('input', () => { userAdjusted = true; scale = Number(scaleInput.value); render(); });
  brightnessInput.addEventListener('input', () => { userAdjusted = true; brightness = Number(brightnessInput.value); render(); });
  warmthInput.addEventListener('input', () => { userAdjusted = true; warmth = Number(warmthInput.value); render(); });
  modeToggle.addEventListener('click', () => { useCutout = !useCutout; updateButtons(); render(); });
  flipBtn.addEventListener('click', () => { userAdjusted = true; flipX = !flipX; updateButtons(); render(); });
  stampBtn.addEventListener('click', () => { showStamp = !showStamp; updateButtons(); render(); });
  resetBtn.addEventListener('click', () => { userAdjusted = false; resetTransform(bgImage ? estimateBackgroundTone(bgImage) : null); });

  canvas.addEventListener('pointerdown', event => {
    if (!activePortrait()) return;
    dragging = true;
    userAdjusted = true;
    dragStartX = event.clientX;
    dragStartY = event.clientY;
    origPosX = posX;
    origPosY = posY;
    canvas.setPointerCapture(event.pointerId);
    canvas.classList.add('dragging');
  });
  canvas.addEventListener('pointermove', event => {
    if (!dragging) return;
    const rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    posX = Math.max(0.05, Math.min(0.95, origPosX + (event.clientX - dragStartX) / rect.width));
    posY = Math.max(0.25, Math.min(1.25, origPosY + (event.clientY - dragStartY) / rect.height));
    render();
  });
  const endDrag = () => { dragging = false; canvas.classList.remove('dragging'); };
  canvas.addEventListener('pointerup', endDrag);
  canvas.addEventListener('pointercancel', endDrag);
  canvas.addEventListener('wheel', event => {
    if (!activePortrait()) return;
    event.preventDefault();
    userAdjusted = true;
    const delta = event.deltaY < 0 ? 0.04 : -0.04;
    scale = Math.max(0.25, Math.min(1.6, Number((scale + delta).toFixed(2))));
    scaleInput.value = String(scale);
    render();
  }, { passive: false });

  downloadBtn.addEventListener('click', async () => {
    if (!temple) return;
    errorEl.textContent = '';
    try {
      const blob = await exportBlob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `云上打卡-${temple.name}.jpg`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 3000);
    } catch (err) {
      errorEl.textContent = err.message;
    }
  });

  saveBtn.addEventListener('click', async () => {
    if (!temple || saving) return;
    errorEl.textContent = '';
    saving = true;
    saveBtn.textContent = '保存中…';
    updateButtons();
    try {
      const blob = await exportBlob();
      await onSave(temple.id, blob);
      dialog.close();
    } catch (err) {
      errorEl.textContent = err.message || '保存失败，请重试。';
    } finally {
      saving = false;
      saveBtn.textContent = '保存到云端打卡册';
      updateButtons();
    }
  });

  return {
    async open(targetTemple) {
      fileSeq++;
      temple = targetTemple;
      bgImage = null;
      rawPortraitCanvas = null;
      aiCutoutCanvas = null;
      fallbackCutoutCanvas = null;
      readingFile = false;
      userAdjusted = false;
      fileInput.value = '';
      errorEl.textContent = '';
      titleEl.textContent = `云上打卡 · ${temple.name}`;
      statusEl.textContent = '请选择一张清晰的半身或全身人物照片（全程在浏览器本地抠图）。';
      showStamp = true;
      resetTransform(null);
      if (!dialog.open) dialog.showModal();
      // Quietly pre-warm the compressed WASM segmenter while the user chooses a photo.
      getSegmenter().catch(() => {});
      try {
        bgImage = await loadImage(templePhotoURL(temple.id));
        if (!userAdjusted) resetTransform(estimateBackgroundTone(bgImage));
        else { updateButtons(); render(); }
      } catch {
        errorEl.textContent = '未能加载寺庙实景底图，请稍后重试。';
      }
    }
  };
}

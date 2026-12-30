/* Offline 3D woodblock. No CDN, assets or third-party engine required. */
(function () {
  'use strict';
  const button = document.getElementById('wood');
  if (!button) return;
  let canvas = button.querySelector('canvas');
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  const TAU = Math.PI * 2;
  const body = { vertices: [], faces: [] }, mallet = { vertices: [], faces: [] };
  const wood = 0xA96838, crown = 0xB87B46;

  function vertex(mesh, x, y, z, nx, ny, nz) {
    const n = Math.hypot(nx, ny, nz);
    return mesh.vertices.push([x, y, z, nx / n, ny / n, nz / n]) - 1;
  }
  function face(mesh, indices, color, grain) {
    mesh.faces.push({ indices, color, grain: grain ? 1 : 0 });
  }
  function ellipsoid(mesh, cx, cy, cz, ax, ay, az, rings, segments, color, slot) {
    const base = mesh.vertices.length;
    for (let i = 0; i <= rings; i++) {
      const t = Math.PI * i / rings;
      for (let j = 0; j < segments; j++) {
        const u = TAU * j / segments;
        const x = Math.sin(t) * Math.cos(u), y = Math.cos(t), z = Math.sin(t) * Math.sin(u);
        vertex(mesh, cx + ax * x, cy + ay * y, cz + az * z, x / ax, y / ay, z / az);
      }
    }
    for (let i = 0; i < rings; i++) {
      for (let j = 0; j < segments; j++) {
        const a = base + i * segments + j, b = base + i * segments + (j + 1) % segments;
        const c = b + segments, d = a + segments;
        if (slot && i >= 25 && i <= 27 && j >= 60 && j < 84) {
          const inner = [a, b, c, d].map(index => {
            const v = mesh.vertices[index];
            return vertex(mesh, v[0] * 0.96, v[1], v[2] + 0.20, 0, 0, -1);
          });
          face(mesh, inner, 0x29170E, false);
          if (i === 25) face(mesh, [a, b, inner[1], inner[0]], 0x5A321A, false);
          if (i === 27) face(mesh, [d, c, inner[2], inner[3]], 0x5A321A, false);
          if (j === 60) face(mesh, [a, d, inner[3], inner[0]], 0x5A321A, false);
          if (j === 83) face(mesh, [b, c, inner[2], inner[1]], 0x5A321A, false);
        } else face(mesh, [a, b, c, d], color, true);
      }
    }
  }
  function scroll(cx) {
    const base = body.vertices.length, rings = 40, sides = 8;
    for (let i = 0; i <= rings; i++) {
      const t = i * Math.PI * 3.1 / rings, radius = 0.145 * (1 - 0.78 * i / rings);
      for (let j = 0; j < sides; j++) {
        const a = j * TAU / sides;
        const nx = Math.cos(t) * Math.cos(a), ny = Math.sin(t) * Math.cos(a), nz = Math.sin(a);
        vertex(body, cx + Math.cos(t) * radius + nx * 0.022,
          0.62 + Math.sin(t) * radius + ny * 0.022, -0.285 + nz * 0.022, nx, ny, nz);
      }
    }
    for (let i = 0; i < rings; i++) {
      for (let j = 0; j < sides; j++) {
        const a = base + i * sides + j, b = base + i * sides + (j + 1) % sides;
        face(body, [a, b, b + sides, a + sides], 0xCA945B, false);
      }
    }
  }
  ellipsoid(body, 0, 0.04, 0, 1.05, 0.66, 0.86, 48, 96, wood, true);
  [-0.30, 0.30].forEach(x => {
    ellipsoid(body, x, 0.61, -0.04, 0.28, 0.20, 0.27, 16, 32, crown, false);
    scroll(x);
  });
  for (let i = 0; i < 20; i++) {
    const t = i * TAU / 20, y = Math.cos(t), z = Math.sin(t);
    vertex(mallet, -0.06, y * 0.049, z * 0.049, 0, y, z);
    vertex(mallet, -1.03, y * 0.049, z * 0.049, 0, y, z);
  }
  for (let i = 0; i < 20; i++) {
    const a = i * 2, b = ((i + 1) % 20) * 2;
    face(mallet, [a, b, b + 1, a + 1], 0x81502B, true);
  }
  face(mallet, Array.from({ length: 20 }, (_, i) => i * 2), 0x81502B, false);
  ellipsoid(mallet, -1.15, 0, 0, 0.23, 0.19, 0.19, 18, 32, crown, false);

  function webglRenderer() {
    const gl = canvas.getContext('webgl', { alpha: true, antialias: true });
    if (!gl) throw new Error('WebGL unavailable');
    function shader(type, source) {
      const s = gl.createShader(type);
      gl.shaderSource(s, source); gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
      return s;
    }
    const program = gl.createProgram();
    gl.attachShader(program, shader(gl.VERTEX_SHADER, `
      attribute vec3 aPosition, aNormal, aColor;
      attribute float aGrain;
      uniform float uYaw, uTilt, uAngle;
      uniform vec3 uOffset;
      varying vec3 vNormal, vPosition, vColor;
      varying float vGrain;
      vec3 turn(vec3 p, float angle) {
        return vec3(p.x*cos(angle)-p.y*sin(angle), p.x*sin(angle)+p.y*cos(angle), p.z);
      }
      vec3 camera(vec3 p) {
        p = vec3(p.x, p.y*cos(uTilt)-p.z*sin(uTilt), p.y*sin(uTilt)+p.z*cos(uTilt));
        return vec3(p.x*cos(uYaw)+p.z*sin(uYaw), p.y, -p.x*sin(uYaw)+p.z*cos(uYaw));
      }
      void main() {
        vec3 p = camera(turn(aPosition, uAngle) + uOffset);
        float depth = p.z + 4.6;
        vec2 screen = vec2(145.0 + p.x*3.5/depth*125.0, 184.0 - p.y*3.5/depth*125.0);
        vec2 clip = screen / vec2(360.0, 280.0) * 2.0 - 1.0;
        gl_Position = vec4(clip.x*depth, -clip.y*depth, 1.285714*depth - 2.285714, depth);
        vNormal = camera(turn(aNormal, uAngle));
        vPosition = aPosition; vColor = aColor; vGrain = aGrain;
      }
    `));
    gl.attachShader(program, shader(gl.FRAGMENT_SHADER, `
      precision mediump float;
      varying vec3 vNormal, vPosition, vColor;
      varying float vGrain;
      void main() {
        vec3 n = normalize(vNormal);
        float light = max(0.0, dot(n, normalize(vec3(-0.40, 0.72, -0.56))));
        float shine = pow(max(0.0, dot(n, normalize(vec3(-0.22, 0.42, -0.88)))), 24.0)*0.21;
        float pattern = 76.0*vPosition.y + 5.0*sin(5.0*vPosition.x) + 9.0*vPosition.z;
        float grain = vGrain*(0.022*sin(pattern) + 0.009*sin(pattern*4.3));
        vec3 color = vColor*(0.48 + 0.57*light + grain) + vec3(1.0, 0.894, 0.741)*shine;
        gl_FragColor = vec4(color, 1.0);
      }
    `));
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(program));
    gl.useProgram(program); gl.enable(gl.DEPTH_TEST);
    const locations = {};
    ['Yaw', 'Tilt', 'Angle', 'Offset'].forEach(name => locations[name] = gl.getUniformLocation(program, 'u' + name));
    const attributes = [['aPosition', 3, 0], ['aNormal', 3, 3], ['aColor', 3, 6], ['aGrain', 1, 9]];
    const buffers = [body, mallet].map(mesh => {
      const data = [];
      mesh.faces.forEach(f => {
        const rgb = [(f.color >> 16 & 255) / 255, (f.color >> 8 & 255) / 255, (f.color & 255) / 255];
        for (let k = 1; k < f.indices.length - 1; k++) {
          [0, k, k + 1].forEach(corner => data.push(...mesh.vertices[f.indices[corner]], ...rgb, f.grain));
        }
      });
      const buffer = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, buffer); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.STATIC_DRAW);
      return { buffer, count: data.length / 10 };
    });
    return function (yaw, tilt, swing) {
      const ratio = Math.min(window.devicePixelRatio || 1, 2);
      const width = Math.round(canvas.clientWidth * ratio), height = Math.round(canvas.clientHeight * ratio);
      if (canvas.width !== width || canvas.height !== height) { canvas.width = width; canvas.height = height; }
      gl.viewport(0, 0, width, height); gl.clearColor(0, 0, 0, 0);
      gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      gl.uniform1f(locations.Yaw, yaw); gl.uniform1f(locations.Tilt, tilt);
      buffers.forEach((mesh, i) => {
        gl.bindBuffer(gl.ARRAY_BUFFER, mesh.buffer);
        attributes.forEach(([name, size, offset]) => {
          const location = gl.getAttribLocation(program, name);
          gl.enableVertexAttribArray(location); gl.vertexAttribPointer(location, size, gl.FLOAT, false, 40, offset * 4);
        });
        gl.uniform1f(locations.Angle, i ? -1 + swing * 0.70 : 0);
        gl.uniform3f(locations.Offset, i ? 1.55 : 0, i ? 0.46 : 0, i ? -0.18 : 0);
        gl.drawArrays(gl.TRIANGLES, 0, mesh.count);
      });
    };
  }

  // The same geometry also works without GPU acceleration.
  function softwareRenderer() {
    const replacement = canvas.cloneNode(true);
    canvas.replaceWith(replacement); canvas = replacement;
    const ctx = canvas.getContext('2d');
    function rotate(p, yaw, tilt, angle) {
      const x = p[0]*Math.cos(angle)-p[1]*Math.sin(angle), y = p[0]*Math.sin(angle)+p[1]*Math.cos(angle);
      const yy = y*Math.cos(tilt)-p[2]*Math.sin(tilt), z = y*Math.sin(tilt)+p[2]*Math.cos(tilt);
      return [x*Math.cos(yaw)+z*Math.sin(yaw), yy, -x*Math.sin(yaw)+z*Math.cos(yaw)];
    }
    return function (yaw, tilt, swing) {
      const ratio = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.round(canvas.clientWidth * ratio); canvas.height = Math.round(canvas.clientHeight * ratio);
      ctx.setTransform(canvas.width / 360, 0, 0, canvas.height / 280, 0, 0);
      const polygons = [];
      [body, mallet].forEach((mesh, index) => {
        const angle = index ? -1 + swing * 0.70 : 0;
        const points = mesh.vertices.map(v => {
          const p = rotate(v, 0, 0, angle);
          if (index) { p[0] += 1.55; p[1] += 0.46; p[2] -= 0.18; }
          const q = rotate(p, yaw, tilt, 0), depth = q[2] + 4.6;
          return [145 + q[0]*3.5/depth*125, 184 - q[1]*3.5/depth*125, depth];
        });
        mesh.faces.forEach(f => {
          const normal = [0, 0, 0];
          f.indices.forEach(i => mesh.vertices[i].slice(3).forEach((n, k) => normal[k] += n));
          const n = rotate(normal, yaw, tilt, angle), len = Math.hypot(...n);
          const shade = 0.48 + 0.57*Math.max(0, (-0.40*n[0]+0.72*n[1]-0.56*n[2])/len);
          polygons.push({ points: f.indices.map(i => points[i]), color: [16, 8, 0].map(shift => Math.min(255, Math.round((f.color >> shift & 255)*shade))) });
        });
      });
      polygons.sort((a, b) => b.points.reduce((s, p) => s+p[2], 0)/b.points.length - a.points.reduce((s, p) => s+p[2], 0)/a.points.length);
      polygons.forEach(p => {
        ctx.beginPath(); p.points.forEach((v, i) => i ? ctx.lineTo(v[0], v[1]) : ctx.moveTo(v[0], v[1])); ctx.closePath();
        ctx.fillStyle = ctx.strokeStyle = 'rgb(' + p.color.join(',') + ')'; ctx.lineWidth = 0.4; ctx.fill(); ctx.stroke();
      });
    };
  }

  let render;
  try { render = webglRenderer(); } catch (_) { render = softwareRenderer(); }
  let yaw = -0.28, tilt = -0.34, targetYaw = yaw, targetTilt = tilt;
  let hitAt = -Infinity, frame = 0;
  function draw(now) {
    frame = 0;
    const moving = !reducedMotion.matches;
    yaw += (targetYaw - yaw) * (moving ? 0.16 : 1);
    tilt += (targetTilt - tilt) * (moving ? 0.16 : 1);
    const elapsed = now - hitAt;
    const p = elapsed / 460;
    const swing = p >= 0 && p < 1 && moving ? (p < 0.18 ? Math.sin(p/0.18*Math.PI/2) : Math.pow(1-(p-0.18)/0.82, 2)) : 0;
    render(yaw, tilt, swing);
    if ((moving && elapsed < 460) || Math.abs(targetYaw-yaw) > 0.001 || Math.abs(targetTilt-tilt) > 0.001) wake();
  }
  function wake() { if (!frame && !document.hidden) frame = requestAnimationFrame(draw); }
  button.addEventListener('pointermove', event => {
    if (event.pointerType === 'touch' || reducedMotion.matches) return;
    const r = button.getBoundingClientRect();
    targetYaw = -0.28 + ((event.clientX-r.left)/r.width-0.5)*0.65;
    targetTilt = -0.34 + ((event.clientY-r.top)/r.height-0.5)*0.18;
    wake();
  });
  button.addEventListener('pointerleave', () => { targetYaw = -0.28; targetTilt = -0.34; wake(); });
  function strike(manual) {
    hitAt = performance.now();
    button.dispatchEvent(new CustomEvent('wood-hit', { bubbles: true, detail: { manual } }));
    wake();
  }
  button.addEventListener('click', () => strike(true));
  button.addEventListener('wood-strike', () => strike(false));
  window.addEventListener('resize', wake);
  // Login and view changes reveal an initially hidden, zero-sized canvas.
  new ResizeObserver(wake).observe(button);
  document.addEventListener('visibilitychange', wake);
  canvas.addEventListener('webglcontextlost', event => { event.preventDefault(); render = softwareRenderer(); wake(); });
  wake();
})();

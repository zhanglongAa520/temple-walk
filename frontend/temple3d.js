const clamp = (value, min, max) => Math.max(min, Math.min(max, value));

function identity() {
  return new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
}

function multiply(a, b) {
  const out = new Float32Array(16);
  for (let column = 0; column < 4; column += 1) {
    for (let row = 0; row < 4; row += 1) {
      out[column * 4 + row] =
        a[row] * b[column * 4] +
        a[4 + row] * b[column * 4 + 1] +
        a[8 + row] * b[column * 4 + 2] +
        a[12 + row] * b[column * 4 + 3];
    }
  }
  return out;
}

function translation(x, y, z) {
  const out = identity();
  out[12] = x; out[13] = y; out[14] = z;
  return out;
}

function scale(x, y, z) {
  const out = identity();
  out[0] = x; out[5] = y; out[10] = z;
  return out;
}

function rotationX(angle) {
  const c = Math.cos(angle), s = Math.sin(angle), out = identity();
  out[5] = c; out[6] = s; out[9] = -s; out[10] = c;
  return out;
}

function rotationY(angle) {
  const c = Math.cos(angle), s = Math.sin(angle), out = identity();
  out[0] = c; out[2] = -s; out[8] = s; out[10] = c;
  return out;
}

function perspective(fov, aspect, near, far) {
  const f = 1 / Math.tan(fov / 2), range = near - far, out = new Float32Array(16);
  out[0] = f / aspect; out[5] = f; out[10] = (far + near) / range; out[11] = -1;
  out[14] = (2 * far * near) / range;
  return out;
}

function lookAt(eye, center, up) {
  const normalize = vector => {
    const length = Math.hypot(...vector) || 1;
    return vector.map(value => value / length);
  };
  const subtract = (a, b) => a.map((value, index) => value - b[index]);
  const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
  const z = normalize(subtract(eye, center));
  const x = normalize(cross(up, z));
  const y = cross(z, x);
  const out = new Float32Array([x[0], y[0], z[0], 0, x[1], y[1], z[1], 0, x[2], y[2], z[2], 0, 0, 0, 0, 1]);
  return multiply(out, translation(-eye[0], -eye[1], -eye[2]));
}

function hash(value) {
  let result = 0;
  for (const character of String(value || 'temple')) result = (result * 31 + character.charCodeAt(0)) >>> 0;
  return result / 0xffffffff;
}

export function templeModelFamily(temple = {}) {
  const mid = String(temple.mid || '');
  const bg = String(temple.bg || '');
  const fg = String(temple.fg || '');
  if (mid.startsWith('pagoda')) return 'pagoda';
  if (bg === 'cliff' && fg === 'niches') return 'cave';
  if (bg === 'cliff') return 'cliff';
  if (mid === 'goldenHall' || mid === 'hallRoyal' || mid === 'bronzeHall') return 'palace';
  if (mid === 'timberGate' || mid === 'hallCross' || mid === 'hall') return 'courtyard';
  return 'hall';
}

function createCube() {
  const positions = [
    -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1,
    1, -1, -1, -1, -1, -1, -1, 1, -1, 1, 1, -1,
    -1, 1, 1, 1, 1, 1, 1, 1, -1, -1, 1, -1,
    -1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1,
    1, -1, 1, 1, -1, -1, 1, 1, -1, 1, 1, 1,
    -1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1
  ];
  const normals = [
    0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1,
    0, 0, -1, 0, 0, -1, 0, 0, -1, 0, 0, -1,
    0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0,
    0, -1, 0, 0, -1, 0, 0, -1, 0, 0, -1, 0,
    1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0,
    -1, 0, 0, -1, 0, 0, -1, 0, 0, -1, 0, 0
  ];
  const indices = [0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7, 8, 9, 10, 8, 10, 11, 12, 13, 14, 12, 14, 15, 16, 17, 18, 16, 18, 19, 20, 21, 22, 20, 22, 23];
  return {positions, normals, indices};
}

function createRoof() {
  const positions = [-1, 0, -1, 1, 0, -1, 1, 0, 1, -1, 0, 1, 0, 0.58, 0, 0];
  const normals = [0, 0.72, -0.7, 0, 0.72, -0.7, 0, 0.72, -0.7, 0, 0.72, -0.7, 0, 1, 0];
  const indices = [0, 1, 4, 1, 2, 4, 2, 3, 4, 3, 0, 4];
  return {positions, normals, indices};
}

function buildMeshes(cube, roof, family) {
  const item = (shape, x, y, z, sx, sy, sz, color) => ({shape, transform:() => multiply(translation(x, y, z), scale(sx, sy, sz)), color});
  const timber = [.4, .22, .13], roofRed = [.52, .13, .08], roofGold = [.62, .38, .12], stone = [.38, .42, .36];
  if (family === 'pagoda') {
    return [
      item(cube, 0, .12, 0, 1.25, .12, 1.05, stone),
      item(cube, 0, .48, 0, .78, .36, .7, [.5, .28, .15]),
      item(roof, 0, .76, 0, 1.05, .24, .9, roofRed),
      item(cube, 0, .96, 0, .6, .2, .55, [.55, .32, .18]),
      item(roof, 0, 1.15, 0, .86, .2, .76, roofRed),
      item(cube, 0, 1.32, 0, .46, .16, .42, [.58, .36, .2]),
      item(roof, 0, 1.48, 0, .68, .18, .6, roofGold),
      item(cube, 0, 1.78, 0, .12, .18, .12, roofGold)
    ];
  }
  if (family === 'cliff') {
    return [
      item(cube, 0, .2, -.82, 1.85, .2, .35, stone),
      item(cube, 0, .72, -.42, 1.18, .5, .34, timber),
      item(roof, 0, 1.24, -.42, 1.42, .3, .52, roofRed),
      item(cube, -.95, 1.08, -.42, .1, .72, .1, [.55, .36, .2]),
      item(cube, .95, 1.08, -.42, .1, .72, .1, [.55, .36, .2]),
      item(cube, 0, .15, .24, 1.95, .16, .26, [.28, .3, .27]),
      item(cube, 0, .12, .72, 1.25, .12, .18, [.32, .34, .3])
    ];
  }
  if (family === 'cave') {
    return [
      item(cube, 0, .42, -.7, 1.9, .6, .35, stone),
      item(cube, -.76, .86, -.36, .12, .35, .12, [.25, .27, .24]),
      item(cube, 0, .86, -.36, .12, .35, .12, [.25, .27, .24]),
      item(cube, .76, .86, -.36, .12, .35, .12, [.25, .27, .24]),
      item(roof, 0, 1.03, .02, 1.45, .24, .5, roofGold),
      item(cube, 0, .24, .58, 1.45, .18, .18, [.48, .42, .27])
    ];
  }
  if (family === 'palace') {
    return [
      item(cube, 0, .12, 0, 1.7, .12, 1.35, [.46, .32, .2]),
      item(cube, 0, .48, 0, 1.24, .45, 1, [.58, .28, .12]),
      item(roof, 0, .94, 0, 1.55, .32, 1.22, roofGold),
      item(cube, 0, 1.28, 0, .85, .25, .7, [.62, .32, .14]),
      item(roof, 0, 1.54, 0, 1.12, .25, .9, roofGold),
      item(cube, 0, 1.8, 0, .2, .22, .2, [.72, .5, .15])
    ];
  }
  if (family === 'courtyard') {
    return [
      item(cube, 0, .1, 0, 1.8, .1, 1.4, [.42, .3, .2]),
      item(cube, 0, .5, -.38, .72, .42, .42, timber),
      item(roof, 0, .94, -.38, .96, .28, .58, roofRed),
      item(cube, -1.12, .46, .1, .3, .4, .58, timber),
      item(roof, -1.12, .86, .1, .44, .2, .72, roofRed),
      item(cube, 1.12, .46, .1, .3, .4, .58, timber),
      item(roof, 1.12, .86, .1, .44, .2, .72, roofRed),
      item(cube, 0, .28, .54, .38, .2, .12, [.68, .46, .22])
    ];
  }
  return [
    item(cube, 0, .48, 0, 1.22, .58, .82, timber),
    item(cube, 0, .03, 0, 1.48, .06, 1.05, [.42, .27, .16]),
    item(cube, -.72, .92, 0, .12, .62, .12, [.55, .35, .2]),
    item(cube, .72, .92, 0, .12, .62, .12, [.55, .35, .2]),
    item(cube, 0, .93, 0, 1.5, .08, 1.02, [.5, .25, .12]),
    item(roof, 0, 1.2, 0, 1.64, .44, 1.18, roofRed),
    item(roof, 0, 1.54, 0, 1.18, .3, .9, [.58, .17, .1]),
    item(cube, 0, .2, 1.08, .28, .18, .11, [.65, .46, .24])
  ];
}

function createProgram(gl) {
  const vertex = gl.createShader(gl.VERTEX_SHADER);
  gl.shaderSource(vertex, 'attribute vec3 aPosition; attribute vec3 aNormal; uniform mat4 uMatrix; uniform mat4 uModel; varying float vLight; void main(){ vec3 n=normalize(mat3(uModel)*aNormal); vLight=max(dot(n,normalize(vec3(-0.45,0.8,0.6))),0.18); gl_Position=uMatrix*uModel*vec4(aPosition,1.0); }');
  gl.compileShader(vertex);
  const fragment = gl.createShader(gl.FRAGMENT_SHADER);
  gl.shaderSource(fragment, 'precision mediump float; uniform vec3 uColor; varying float vLight; void main(){ gl_FragColor=vec4(uColor*(0.62+vLight*0.5),1.0); }');
  gl.compileShader(fragment);
  const program = gl.createProgram();
  gl.attachShader(program, vertex); gl.attachShader(program, fragment); gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error('3D 模型着色器不可用');
  return program;
}

function fallback(canvas, temple) {
  const context = canvas.getContext('2d');
  if (!context) return () => {};
  const paint = () => {
    const width = canvas.width = canvas.clientWidth * devicePixelRatio;
    const height = canvas.height = canvas.clientHeight * devicePixelRatio;
    context.clearRect(0, 0, width, height);
    context.fillStyle = '#d9dfd0'; context.fillRect(0, 0, width, height);
    context.fillStyle = '#9aa98d'; context.beginPath(); context.moveTo(width * .08, height * .8); context.lineTo(width * .48, height * .28); context.lineTo(width * .94, height * .8); context.closePath(); context.fill();
    context.fillStyle = '#7a4a35'; context.fillRect(width * .33, height * .48, width * .34, height * .3);
    context.fillStyle = '#a54231'; context.beginPath(); context.moveTo(width * .26, height * .5); context.lineTo(width * .5, height * .3); context.lineTo(width * .74, height * .5); context.closePath(); context.fill();
    context.fillStyle = '#f7f0dc'; context.fillRect(width * .46, height * .58, width * .08, height * .2);
    context.fillStyle = '#394638'; context.font = `${Math.max(12, width / 38)}px sans-serif`; context.fillText(`${temple?.name || '寺庙'} · 3D 预览`, width * .06, height * .93);
  };
  paint();
  return paint;
}

export function createTempleViewer({canvas, resetButton, statusElement} = {}) {
  if (!canvas) return {setTemple() {}, reset() {}, dispose() {}};
  let temple = null;
  let yaw = -0.55, pitch = 0.2, distance = 7.4, dragging = false, previous = null, frame = 0;
  const fallbackPaint = () => fallback(canvas, temple);
  let render = fallbackPaint;
  let gl = null;
  let setModel = () => {};
  try { gl = canvas.getContext('webgl', {alpha: true, antialias: true}); } catch (_) {}
  if (gl) {
    try {
      const program = createProgram(gl), cube = createCube(), roof = createRoof();
      const position = gl.getAttribLocation(program, 'aPosition'), normal = gl.getAttribLocation(program, 'aNormal');
      const matrix = gl.getUniformLocation(program, 'uMatrix'), model = gl.getUniformLocation(program, 'uModel'), color = gl.getUniformLocation(program, 'uColor');
      const createBuffer = (target, data) => { const buffer = gl.createBuffer(); gl.bindBuffer(target, buffer); gl.bufferData(target, new Float32Array(data), gl.STATIC_DRAW); return buffer; };
      let meshes = buildMeshes(cube, roof, 'hall');
      setModel = value => {meshes = buildMeshes(cube, roof, templeModelFamily(value));};
      const buffers = new Map();
      const bufferFor = (shape, key) => {
        if (buffers.has(key)) return buffers.get(key);
        const result = {position:createBuffer(gl.ARRAY_BUFFER, shape.positions), normal:createBuffer(gl.ARRAY_BUFFER, shape.normals), index:gl.createBuffer(), count:shape.indices.length};
        gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, result.index); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(shape.indices), gl.STATIC_DRAW); buffers.set(key, result); return result;
      };
      render = () => {
        const pixelRatio = globalThis.devicePixelRatio || 1;
        const width = Math.max(1, Math.floor(canvas.clientWidth * pixelRatio)), height = Math.max(1, Math.floor(canvas.clientHeight * pixelRatio));
        if (canvas.width !== width || canvas.height !== height) {canvas.width = width; canvas.height = height;}
        gl.viewport(0, 0, width, height); gl.enable(gl.DEPTH_TEST); gl.clearColor(.84, .87, .8, 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
        gl.useProgram(program);
        const camera = [Math.sin(yaw) * distance, 3.0 + Math.sin(pitch) * 2.0, Math.cos(yaw) * distance];
        const matrixValue = multiply(perspective(.75, width / height, .1, 60), lookAt(camera, [0, .55, 0], [0, 1, 0]));
        gl.uniformMatrix4fv(matrix, false, matrixValue);
        const variation = hash(temple?.id);
        for (const item of meshes) {
          const buffer = bufferFor(item.shape, item.shape === cube ? 'cube' : 'roof');
          gl.bindBuffer(gl.ARRAY_BUFFER, buffer.position); gl.enableVertexAttribArray(position); gl.vertexAttribPointer(position, 3, gl.FLOAT, false, 0, 0);
          gl.bindBuffer(gl.ARRAY_BUFFER, buffer.normal); gl.enableVertexAttribArray(normal); gl.vertexAttribPointer(normal, 3, gl.FLOAT, false, 0, 0);
          gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, buffer.index); gl.uniformMatrix4fv(model, false, item.transform());
          const tint = item.color.map((value, index) => index === 0 ? value + variation * .05 : value);
          gl.uniform3fv(color, tint); gl.drawElements(gl.TRIANGLES, buffer.count, gl.UNSIGNED_SHORT, 0);
        }
        frame = requestAnimationFrame(render);
      };
      if (statusElement) statusElement.textContent = '原生 3D 预览 · 可拖动旋转';
    } catch (error) {
      gl = null; if (statusElement) statusElement.textContent = '3D 预览已降级为示意图';
    }
  } else if (statusElement) statusElement.textContent = '当前浏览器不支持 WebGL，已显示示意图';

  const resize = () => {if (!gl) fallbackPaint();};
  const pointerDown = event => {dragging = true; previous = [event.clientX, event.clientY]; canvas.setPointerCapture?.(event.pointerId);};
  const pointerMove = event => {if (!dragging || !previous) return; yaw += (event.clientX - previous[0]) * .01; pitch = clamp(pitch + (event.clientY - previous[1]) * .008, -.35, .65); previous = [event.clientX, event.clientY];};
  const pointerUp = () => {dragging = false; previous = null;};
  const wheel = event => {event.preventDefault(); distance = clamp(distance + event.deltaY * .006, 4.8, 11);};
  canvas.addEventListener('pointerdown', pointerDown); canvas.addEventListener('pointermove', pointerMove); canvas.addEventListener('pointerup', pointerUp); canvas.addEventListener('pointercancel', pointerUp); canvas.addEventListener('wheel', wheel, {passive:false});
  resetButton?.addEventListener('click', () => {yaw = -.55; pitch = .2; distance = 7.4;});
  globalThis.addEventListener?.('resize', resize);
  const setTemple = value => {temple = value || null; setModel(temple); if (!gl) fallbackPaint();};
  const reset = () => {yaw = -.55; pitch = .2; distance = 7.4;};
  const dispose = () => {cancelAnimationFrame(frame); globalThis.removeEventListener?.('resize', resize); canvas.removeEventListener('pointerdown', pointerDown); canvas.removeEventListener('pointermove', pointerMove); canvas.removeEventListener('pointerup', pointerUp); canvas.removeEventListener('pointercancel', pointerUp); canvas.removeEventListener('wheel', wheel);};
  if (gl) requestAnimationFrame(render);
  return {setTemple, reset, dispose};
}

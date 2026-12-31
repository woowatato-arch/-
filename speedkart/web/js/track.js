/* 트랙: 코스 계산(중심선·이탈 판정)과 배경 만들기 */
(() => {
const U = SK.U;

SK.TRACKS = [
  { id: 'coast', name: '햇살 해안 서킷', sub: '초보자용 · 부스터 패드 5개', half: 11, wall: 0, soft: 13, hard: 27, seed: 7,
    pads: [[0.08, 0], [0.24, -3.5], [0.44, 3.2], [0.64, -2.5], [0.85, 0]],
    points: [[0,0],[0,130],[14,235],[74,300],[160,300],[222,240],[250,160],[318,108],[408,92],[462,30],[446,-58],[372,-108],[276,-104],[200,-74],[116,-96],[46,-104],[5,-60]] },
  { id: 'city', name: '네온 시티 서킷', sub: '야간 드리프트 · 부스터 패드 6개', half: 10, wall: 15, soft: 99, hard: 99, seed: 21, night: true,
    pads: [[0.06, 0], [0.20, 2.8], [0.38, -2.8], [0.55, 0], [0.73, 3.0], [0.90, -2.0]],
    points: [[0,0],[0,150],[24,222],[88,238],[134,190],[134,110],[166,42],[232,34],[272,88],[272,180],[300,252],[372,262],[418,206],[410,120],[352,62],[352,-10],[404,-74],[388,-152],[312,-172],[252,-126],[190,-92],[126,-112],[72,-134],[20,-108]] },
];

SK.makeTrack = def => {
  const curve = new THREE.CatmullRomCurve3(def.points.map(p => new THREE.Vector3(p[0], 0, p[1])), true, 'centripetal');
  curve.arcLengthDivisions = 1200;
  const L0 = curve.getLength(), N = Math.round(L0 / 2), pts = curve.getSpacedPoints(N);
  const t = { def, N, half: def.half, wall: def.wall, px: [], pz: [], tx: [], tz: [], hd: [], k: [] };
  for (let i = 0; i < N; i++) { t.px.push(pts[i].x); t.pz.push(pts[i].z); }
  let L = 0;
  for (let i = 0; i < N; i++) { const j = (i + 1) % N; L += Math.hypot(t.px[j] - t.px[i], t.pz[j] - t.pz[i]); }
  t.L = L; t.ds = L / N;
  for (let i = 0; i < N; i++) {
    const a = (i + N - 1) % N, b = (i + 1) % N, dx = t.px[b] - t.px[a], dz = t.pz[b] - t.pz[a], d = Math.hypot(dx, dz);
    t.tx.push(dx / d); t.tz.push(dz / d); t.hd.push(Math.atan2(dx, dz));
  }
  const raw = t.hd.map((h, i) => U.ang(t.hd[(i + 1) % N] - t.hd[(i + N - 1) % N]) / (2 * t.ds));
  for (let i = 0; i < N; i++) { let s = 0; for (let j = -3; j <= 3; j++) s += raw[(i + j + N) % N]; t.k.push(s / 7); } // +는 왼쪽 코너

  t.wrap = s => ((s % L) + L) % L;
  /* 거리 s, 옆 위치 lat(+오른쪽) → 좌표 */
  t.at = (s, lat, out = {}) => {
    const f = t.wrap(s) / t.ds, i = Math.floor(f) % N, j = (i + 1) % N, u = f - Math.floor(f);
    const tx = U.lerp(t.tx[i], t.tx[j], u), tz = U.lerp(t.tz[i], t.tz[j], u);
    out.x = U.lerp(t.px[i], t.px[j], u) - tz * lat; out.z = U.lerp(t.pz[i], t.pz[j], u) + tx * lat;
    out.h = Math.atan2(tx, tz); return out;
  };
  t.curv = s => t.k[Math.floor(t.wrap(s) / t.ds) % N];
  /* 마지막 위치 근처에서만 찾기 때문에 지름길로 건너뛸 수 없음 */
  t.locate = (o, full) => {
    let bi = o.idx || 0, bd = 1e18; const w = full ? N >> 1 : 14, c = o.idx || 0;
    for (let q = -w; q <= w; q++) { const i = (c + q + N * 2) % N, dx = o.x - t.px[i], dz = o.z - t.pz[i], d = dx * dx + dz * dz; if (d < bd) { bd = d; bi = i; } }
    const dx = o.x - t.px[bi], dz = o.z - t.pz[bi];
    o.idx = bi; o.s = t.wrap(bi * t.ds + dx * t.tx[bi] + dz * t.tz[bi]); o.lat = -dx * t.tz[bi] + dz * t.tx[bi];
  };
  t.distTo = (x, z) => { let bd = 1e18; for (let i = 0; i < N; i += 2) { const a = x - t.px[i], b = z - t.pz[i], d = a * a + b * b; if (d < bd) bd = d; } return Math.sqrt(bd); };
  t.box = { x0: Math.min(...t.px), x1: Math.max(...t.px), z0: Math.min(...t.pz), z1: Math.max(...t.pz) };
  t.pads = (def.pads || []).map(([frac, lat]) => {
    const s = t.wrap(frac * t.L), p = t.at(s, lat);
    return { s, lat, x: p.x, z: p.z, h: p.h, w: 4.8, len: 8.5 };
  });
  return t;
};

/* ---------- 모양 합치기 도구: 여러 도형을 한 덩어리로 ---------- */
const M = new THREE.Matrix4(), Q = new THREE.Quaternion(), E = new THREE.Euler(), V = (x, y, z) => new THREE.Vector3(x, y, z);
SK.part = (geo, color, x = 0, y = 0, z = 0, rx = 0, ry = 0, rz = 0, sx = 1, sy = sx, sz = sx) => {
  const g = geo.index ? geo.toNonIndexed() : geo.clone();
  g.applyMatrix4(M.compose(V(x, y, z), Q.setFromEuler(E.set(rx, ry, rz)), V(sx, sy, sz)));
  const n = g.attributes.position.count, a = new Float32Array(n * 3), c = new THREE.Color(color);
  for (let i = 0; i < n; i++) { a[i * 3] = c.r; a[i * 3 + 1] = c.g; a[i * 3 + 2] = c.b; }
  g.setAttribute('color', new THREE.BufferAttribute(a, 3)); g.deleteAttribute('uv'); return g;
};
SK.merge = parts => THREE.mergeGeometries(parts);

SK.canvasTex = (w, h, draw, repeat) => {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'), w, h);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 8;
  if (repeat) t.wrapS = t.wrapT = THREE.RepeatWrapping; return t;
};

/* ---------- 배경 만들기 ---------- */
SK.buildWorld = (track, scene) => {
  const g = new THREE.Group(), def = track.def, night = !!def.night, R = U.rng(def.seed), { N, half } = track;
  const box = track.box, cx = (box.x0 + box.x1) / 2, cz = (box.z0 + box.z1) / 2, anim = [];
  const lam = o => new THREE.MeshLambertMaterial(o), bas = o => new THREE.MeshBasicMaterial(o);
  const add = (geo, mat, cast, recv) => { const m = new THREE.Mesh(geo, mat); m.castShadow = !!cast; m.receiveShadow = !!recv; g.add(m); return m; };

  /* 트랙을 따라가는 띠 */
  const ribbon = (a, ya, b, yb, vRep, colorAt) => {
    const pos = [], uv = [], col = [], idx = []; if (Math.abs(ya - yb) < .3 && a > b) { [a, b] = [b, a]; [ya, yb] = [yb, ya]; } // 윗면이 항상 위를 보게
    for (let i = 0; i <= N; i++) {
      const j = i % N, rx = -track.tz[j], rz = track.tx[j];
      pos.push(track.px[j] + rx * a, ya, track.pz[j] + rz * a, track.px[j] + rx * b, yb, track.pz[j] + rz * b);
      const v = i / N * Math.round(track.L / (vRep || 10)); uv.push(0, v, 1, v);
      if (i < N) { const q = i * 2; idx.push(q, q + 1, q + 2, q + 1, q + 3, q + 2); }
    }
    let geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
    const nor = []; for (let i = 0; i <= N; i++) { const j = i % N; if (Math.abs(ya - yb) > .3) { const s = -Math.sign(a); for (let q = 0; q < 2; q++) nor.push(-track.tz[j] * s, 0, track.tx[j] * s); } else nor.push(0, 1, 0, 0, 1, 0); }
    geo.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3)); geo.setIndex(idx);
    if (colorAt) {
      geo = geo.toNonIndexed(); const c = new THREE.Color();
      for (let i = 0; i < N; i++) { c.set(colorAt(i)); for (let q = 0; q < 6; q++) col.push(c.r, c.g, c.b); }
      geo.setAttribute('color', new THREE.Float32BufferAttribute(col, 3));
    }
    return geo;
  };

  /* 하늘 */
  const top = night ? 0x0b0a2a : 0x1487e8, mid = night ? 0x3a1a6b : 0x7fd4ff, low = night ? 0xc2418f : 0xfff1cf, fogC = night ? 0x2a1552 : 0xbfeaff;
  const sunDir = V(night ? -.5 : .55, night ? .42 : .5, .6).normalize();
  const sky = add(new THREE.SphereGeometry(900, 24, 16), new THREE.ShaderMaterial({
    side: THREE.BackSide, depthWrite: false, fog: false,
    uniforms: { a: { value: new THREE.Color(top) }, b: { value: new THREE.Color(mid) }, c: { value: new THREE.Color(low) }, s: { value: sunDir }, sc: { value: new THREE.Color(night ? 0xfff0d0 : 0xfffbe0) }, n: { value: night ? 1 : 0 } },
    vertexShader: 'varying vec3 d;void main(){d=normalize(position);gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader: `varying vec3 d;uniform vec3 a,b,c,s,sc;uniform float n;void main(){vec3 v=normalize(d);float h=max(v.y,0.);
      vec3 col=mix(c,b,smoothstep(0.,.17,h));col=mix(col,a,smoothstep(.12,.62,h));float m=dot(v,s);
      col=mix(col,sc,smoothstep(mix(.9955,.9965,n),mix(.9965,.997,n),m));col+=sc*pow(max(m,0.),mix(60.,90.,n))*.35;gl_FragColor=vec4(col,1.);
      #include <colorspace_fragment>
      }` }));
  sky.frustumCulled = false; sky.renderOrder = -10; anim.push((dt, cam) => sky.position.copy(cam.position));
  scene.fog = new THREE.Fog(fogC, night ? 120 : 220, night ? 620 : 880);
  scene.background = new THREE.Color(fogC);

  /* 빛 */
  g.add(new THREE.HemisphereLight(night ? 0x9a8cff : 0xe4f5ff, night ? 0x4a2a70 : 0xdcc58d, night ? 3.0 : 1.95));
  const sun = new THREE.DirectionalLight(night ? 0xc9b8ff : 0xfff1d0, night ? 1.55 : 2.65);
  sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024); sun.shadow.bias = -.0006; sun.shadow.normalBias = .05;
  Object.assign(sun.shadow.camera, { left: -48, right: 48, top: 48, bottom: -48, near: 10, far: 260 });
  const sunOff = V(night ? -45 : 60, 100, 45); g.add(sun, sun.target);

  /* 도로 */
  const road = SK.canvasTex(256, 512, (c, w, h) => {
    c.fillStyle = night ? '#2b2a45' : '#5d6675'; c.fillRect(0, 0, w, h);
    for (let i = 0; i < 2600; i++) { c.fillStyle = `rgba(${R() > .5 ? '255,255,255' : '0,0,0'},${R() * .06})`; c.fillRect(R() * w, R() * h, 2 + R() * 3, 2 + R() * 6); }
    c.fillStyle = night ? 'rgba(90,70,170,.18)' : 'rgba(30,36,50,.13)'; c.fillRect(w * .2, 0, w * .16, h); c.fillRect(w * .64, 0, w * .16, h);
    c.fillStyle = night ? '#4be3ff' : '#ffffff'; c.fillRect(w * .025, 0, 6, h); c.fillRect(w * .975 - 6, 0, 6, h);
    c.fillStyle = night ? '#ffd166' : '#ffe08a'; c.fillRect(w / 2 - 3, h * .1, 6, h * .32); c.fillRect(w / 2 - 3, h * .6, 6, h * .32);
  }, true);
  add(ribbon(-half, 0, half, 0, 24), lam({ map: road, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1 }), false, true);
  const curbC = night ? [0xff3fa4, 0x3b2d78] : [0xff5340, 0xffffff];
  const curbM = (night ? bas : lam)({ vertexColors: true, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 });
  for (const s of [-1, 1]) add(ribbon(s * half, .05, s * (half + 1.3), .1, 10, i => curbC[(i >> 1) & 1]), curbM, false, !night);

  /* 출발선과 출발문 */
  const line = SK.canvasTex(256, 64, (c, w, h) => { for (let x = 0; x < 16; x++) for (let y = 0; y < 4; y++) { c.fillStyle = (x + y) & 1 ? '#fff' : '#16203a'; c.fillRect(x * 16, y * 16, 16, 16); } });
  const place = (m, s, lat, y, turn = 0) => { const p = track.at(s, lat); m.position.set(p.x, y, p.z); m.rotation.y = p.h + turn; return m; };
  const lg = new THREE.PlaneGeometry(half * 2, 5); lg.rotateX(-Math.PI / 2);
  place(add(lg, lam({ map: line, polygonOffset: true, polygonOffsetFactor: -4, polygonOffsetUnits: -4 }), false, true), 0, 0, .04);
  const pole = night ? 0x5b45c9 : 0xffc400;
  const gate = SK.merge([
    SK.part(new THREE.CylinderGeometry(.55, .75, 10, 10), pole, half + 3, 5, 0), SK.part(new THREE.CylinderGeometry(.55, .75, 10, 10), pole, -half - 3, 5, 0),
    SK.part(new THREE.BoxGeometry(half * 2 + 9, .5, 1.6), pole, 0, 10.6, 0), SK.part(new THREE.BoxGeometry(half * 2 + 9, .5, 1.6), pole, 0, 7.2, 0),
    SK.part(new THREE.SphereGeometry(1, 12, 8), 0xff5340, half + 3, 11, 0), SK.part(new THREE.SphereGeometry(1, 12, 8), 0xff5340, -half - 3, 11, 0)]);
  place(add(gate, lam({ vertexColors: true }), true), 0, 0, 0);
  const sign = SK.canvasTex(1024, 128, (c, w, h) => {
    c.fillStyle = night ? '#1a1040' : '#14264d'; c.fillRect(0, 0, w, h);
    for (let x = 0; x < 6; x++) for (let y = 0; y < 4; y++) { c.fillStyle = (x + y) & 1 ? '#fff' : '#14264d'; c.fillRect(x * 32, y * 32, 32, 32); c.fillRect(w - 192 + x * 32, y * 32, 32, 32); }
    c.fillStyle = '#ffd23f'; c.font = '84px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText('스피드 카트', w / 2, h / 2 + 4);
  });
  for (const f of [0, Math.PI]) { const m = add(new THREE.PlaneGeometry(half * 2 + 8, 3.1), bas({ map: sign })); place(m, f ? -.55 : .55, 0, 8.9, f); }

  /* 부스터 패드 (움직이는 발광 화살표) */
  if (track.pads && track.pads.length) {
    const padTex = SK.canvasTex(128, 256, (c, W, H) => {
      c.fillStyle = night ? '#180d3f' : '#0f2854'; c.fillRect(0, 0, W, H);
      c.strokeStyle = night ? '#25e0ff' : '#35d9ff'; c.lineWidth = 8; c.strokeRect(4, 4, W - 8, H - 8);
      for (let i = 0; i < 3; i++) {
        const y = 30 + i * 80;
        const grad = c.createLinearGradient(0, y, 0, y + 58);
        grad.addColorStop(0, '#fff08a'); grad.addColorStop(0.5, night ? '#ff3fa4' : '#ff7a1f'); grad.addColorStop(1, '#25e0ff');
        c.fillStyle = grad;
        c.beginPath(); c.moveTo(W / 2, y); c.lineTo(W - 18, y + 42); c.lineTo(W - 18, y + 66);
        c.lineTo(W / 2, y + 26); c.lineTo(18, y + 66); c.lineTo(18, y + 42); c.closePath(); c.fill();
      }
    }, true);
    const pGeo = new THREE.PlaneGeometry(4.8, 8.5); pGeo.rotateX(-Math.PI / 2);
    const pMat = bas({ map: padTex, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -5, polygonOffsetUnits: -5 });
    for (const pd of track.pads) {
      const m = add(pGeo, pMat, false, false);
      m.position.set(pd.x, 0.08, pd.z); m.rotation.y = pd.h;
    }
    anim.push(dt => { padTex.offset.y -= dt * 1.4; });
  }

  /* 급한 코너 바깥쪽 화살표 표지판 */
  const arrow = SK.canvasTex(128, 128, (c, w, h) => {
    c.fillStyle = night ? '#ff2e93' : '#ff5340'; c.fillRect(0, 0, w, h); c.strokeStyle = '#fff'; c.lineWidth = 20; c.lineJoin = 'miter';
    for (const x of [28, 72]) { c.beginPath(); c.moveTo(x, 24); c.lineTo(x + 34, 64); c.lineTo(x, 104); c.stroke(); }
  });
  const chev = []; for (let i = 0; i < N; i += 7) if (Math.abs(track.k[i]) > .0135) chev.push(i);
  const off = track.wall ? track.wall + .9 : half + 4.5;
  if (chev.length) for (const dir of [1, -1]) {
    const list = chev.filter(i => Math.sign(track.k[i]) === dir); if (!list.length) continue;
    const pg = new THREE.PlaneGeometry(3, 2.4), uv = pg.attributes.uv; if (dir > 0) for (let q = 0; q < 4; q++) uv.setX(q, 1 - uv.getX(q)); // 왼쪽 코너면 화살표도 왼쪽
    const im = new THREE.InstancedMesh(pg, bas({ map: arrow, side: THREE.DoubleSide }), list.length), o = new THREE.Object3D();
    list.forEach((i, n) => { const p = track.at(i * track.ds, dir * off); o.position.set(p.x, 2.3, p.z); o.rotation.y = p.h + Math.PI + dir * .35; o.updateMatrix(); im.setMatrixAt(n, o.matrix); });
    im.frustumCulled = false; g.add(im);
  }

  /* 여러 개 뿌리기 */
  const scatter = (geo, mat, spots, cast = true) => {
    const im = new THREE.InstancedMesh(geo, mat, Math.max(1, spots.length)), o = new THREE.Object3D(); im.count = spots.length;
    spots.forEach((p, i) => { o.position.set(p.x, p.y || 0, p.z); o.rotation.set(0, p.r || 0, 0); o.scale.setScalar(p.s || 1); o.updateMatrix(); im.setMatrixAt(i, o.matrix); });
    im.castShadow = cast; im.frustumCulled = false; g.add(im); return im;
  };
  const spots = (n, dmin, dmax, s0, s1, gap = 0) => { const a = []; for (let q = 0; q < n * 40 && a.length < n; q++) { const x = box.x0 - 160 + R() * (box.x1 - box.x0 + 320), z = box.z0 - 160 + R() * (box.z1 - box.z0 + 320), d = track.distTo(x, z); if (d < dmin || d > dmax) continue; if (gap && a.some(p => Math.hypot(p.x - x, p.z - z) < gap)) continue; a.push({ x, z, r: R() * 6.28, s: s0 + R() * (s1 - s0) }); } return a; };
  const along = (step, lat, f) => { const a = []; for (let s = step / 2; s < track.L; s += step) for (const sd of [-1, 1]) { const p = track.at(s, sd * lat); if (track.distTo(p.x, p.z) < lat - 1.2) continue; a.push(Object.assign(p, { r: p.h + (sd > 0 ? 0 : Math.PI) }, f ? f(s, sd) : {})); } return a; };
  const vc = lam({ vertexColors: true }), vcb = bas({ vertexColors: true });

  if (!night) {
    /* ===== 해안 ===== */
    const S = 1100, C = 2048, sc = C / S, X = x => (x - cx) * sc + C / 2, Y = z => (z - cz) * sc + C / 2;
    const land = SK.canvasTex(C, C, c => {
      const path = () => { c.beginPath(); for (let i = 0; i < N; i++) c.lineTo(X(track.px[i]), Y(track.pz[i])); c.closePath(); };
      c.lineJoin = 'round';
      const st = (w, col, fill) => { path(); c.lineWidth = w * 2 * sc; c.strokeStyle = col; c.stroke(); if (fill) { c.fillStyle = col; c.fill(); } };
      st(half + 48, 'rgba(255,255,255,.35)', 1); st(half + 44, 'rgba(255,255,255,.85)', 1); st(half + 41, '#ffe2a0', 1); st(half + 31, '#f7d489', 1); st(half + 21, '#7ed04b', 1); st(half + 9, '#6cc23f', 0);
      c.globalCompositeOperation = 'source-atop';
      for (let i = 0; i < 900; i++) { const x = box.x0 - 60 + R() * (box.x1 - box.x0 + 120), z = box.z0 - 60 + R() * (box.z1 - box.z0 + 120), d = track.distTo(x, z); if (d > half + 19 && !(d > half + 26 && d < 60)) { if (d < half + 32) continue; } if (d > half + 20 && R() > .5) continue; c.fillStyle = R() > .5 ? 'rgba(160,226,92,.45)' : 'rgba(72,160,52,.32)'; c.beginPath(); c.ellipse(X(x), Y(z), (2 + R() * 7) * sc, (1.5 + R() * 4) * sc, R() * 3, 0, 7); c.fill(); }
      c.globalCompositeOperation = 'source-over';
    });
    land.generateMipmaps = true;
    const lm = new THREE.PlaneGeometry(S, S); lm.rotateX(-Math.PI / 2);
    // 그림의 위쪽이 -z 방향이므로 그대로 맞음
    const lo = add(lm, lam({ map: land, transparent: true, alphaTest: .02 }), false, true); lo.position.set(cx, -.1, cz); lo.renderOrder = -5;
    const wave = SK.canvasTex(256, 256, (c, w, h) => { c.fillStyle = '#19b8d6'; c.fillRect(0, 0, w, h); for (let i = 0; i < 46; i++) { const x = R() * w, y = R() * h; c.strokeStyle = `rgba(255,255,255,${.12 + R() * .3})`; c.lineWidth = 2 + R() * 2; for (const dx of [-w, 0, w]) { c.beginPath(); c.arc(x + dx, y + 30, 34, -2, -1.1); c.stroke(); } } }, true);
    wave.repeat.set(70, 70);
    const sg = new THREE.PlaneGeometry(2600, 2600); sg.rotateX(-Math.PI / 2);
    const sea = add(sg, lam({ map: wave }), false, false); sea.position.set(cx, -1.2, cz); sea.renderOrder = -6;
    anim.push(dt => { wave.offset.x += dt * .02; wave.offset.y += dt * .035; });

    /* 야자수 */
    const leaf = new THREE.SphereGeometry(1, 6, 4), pp = [];
    for (let i = 0; i < 5; i++) pp.push(SK.part(new THREE.CylinderGeometry(.3 - i * .025, .36 - i * .025, 1.7, 7), i & 1 ? 0xb07a44 : 0xc08c52, i * i * .07, .8 + i * 1.6, 0, 0, 0, -.05 * i));
    for (let i = 0; i < 7; i++) { const a = i / 7 * 6.28; pp.push(SK.part(leaf, i & 1 ? 0x2fae5a : 0x45c767, 1.25 + Math.cos(a) * 1.9, 8 - .25, Math.sin(a) * 1.9, 0, -a, -.35, 2.3, .16, .62)); }
    pp.push(SK.part(leaf, 0x7a4a24, 1.4, 7.7, .4, 0, 0, 0, .35), SK.part(leaf, 0x7a4a24, 1.1, 7.6, -.35, 0, 0, 0, .35));
    const palm = SK.merge(pp);
    scatter(palm, vc, along(34, half + 9, () => ({ s: .9 + R() * .35, r: R() * 6.28 })).concat(spots(70, half + 16, half + 36, .9, 1.4, 9)));
    /* 덤불과 꽃 */
    const bush = SK.merge([SK.part(new THREE.IcosahedronGeometry(1.2, 1), 0x3fae49, 0, .6), SK.part(new THREE.IcosahedronGeometry(.9, 1), 0x56c455, 1, .5, .3), SK.part(new THREE.IcosahedronGeometry(.16, 0), 0xffffff, .3, 1.7, .4), SK.part(new THREE.IcosahedronGeometry(.18, 0), 0xff7ab8, -.4, 1.6, .5), SK.part(new THREE.IcosahedronGeometry(.18, 0), 0xffd23f, 1.2, 1.35, .6)]);
    scatter(bush, vc, spots(130, half + 5, half + 20, .6, 1.2, 4));
    /* 파라솔 */
    const um = []; for (let i = 0; i < 8; i++) { const c = new THREE.ConeGeometry(2.2, .9, 2, 1, false, i * .785, .785); um.push(SK.part(c, i & 1 ? 0xffffff : 0xff5f57, 0, 2.7)); }
    um.push(SK.part(new THREE.CylinderGeometry(.07, .07, 2.8, 5), 0xffffff, 0, 1.4), SK.part(new THREE.BoxGeometry(.9, .16, 2.2), 0x35c2e0, 1.6, .3), SK.part(new THREE.BoxGeometry(.9, .16, 1), 0x35c2e0, 1.6, .65, -1.35, .7));
    scatter(SK.merge(um), lam({ vertexColors: true, side: THREE.DoubleSide }), spots(34, half + 27, half + 38, .9, 1.15, 9));
    /* 관중석 */
    const seat = [], cc = [0xff5340, 0xffc400, 0x1f7bff, 0x16c79a, 0xffffff, 0xff6fae];
    for (let r = 0; r < 4; r++) { seat.push(SK.part(new THREE.BoxGeometry(1.7, 1 + r, 30), r & 1 ? 0xe9eef5 : 0xcfd8e6, r * 1.7, (1 + r) / 2, 0)); for (let i = 0; i < 15; i++) if (R() > .15) { const c = cc[R() * 6 | 0]; seat.push(SK.part(new THREE.CapsuleGeometry(.34, .4, 2, 6), c, r * 1.7, 1.55 + r, -14 + i * 2), SK.part(new THREE.SphereGeometry(.32, 6, 5), 0xffd9b0, r * 1.7, 2.3 + r, -14 + i * 2)); } }
    seat.push(SK.part(new THREE.BoxGeometry(8.5, .3, 32), 0xff5340, 3, 8, 0, 0, 0, .12), SK.part(new THREE.CylinderGeometry(.15, .15, 8, 6), 0xffffff, 6.4, 4, 15), SK.part(new THREE.CylinderGeometry(.15, .15, 8, 6), 0xffffff, 6.4, 4, -15));
    const sm = SK.merge(seat); for (const [s, sd] of [[34, 1], [34, -1], [80, -1]]) { const p = track.at(s, sd * (half + 6)); const m = add(sm, vc, true); m.position.set(p.x, 0, p.z); m.rotation.y = p.h + (sd > 0 ? Math.PI : 0); }
    /* 등대·열기구·섬·구름 */
    const lh = []; for (let i = 0; i < 5; i++) lh.push(SK.part(new THREE.CylinderGeometry(3.4 - i * .35, 3.75 - i * .35, 6, 16), i & 1 ? 0xff5340 : 0xffffff, 0, 3 + i * 6));
    lh.push(SK.part(new THREE.CylinderGeometry(2.8, 2.8, .6, 16), 0x14264d, 0, 30.3), SK.part(new THREE.CylinderGeometry(1.5, 1.5, 3, 12), 0xfff2a8, 0, 32), SK.part(new THREE.ConeGeometry(2.2, 2.4, 16), 0xff5340, 0, 34.7), SK.part(new THREE.CylinderGeometry(9, 14, 3, 9), 0xa9937a, 0, -.6));
    const lhm = add(SK.merge(lh), vc, false); lhm.position.set(-105, 0, 210);
    const lh2 = add(lhm.geometry, vc); lh2.position.set(box.x1 + 95, 0, -20);
    const bl = []; for (let i = 0; i < 12; i++) bl.push(SK.part(new THREE.SphereGeometry(6, 3, 12, i * .5236, .5236), [0xff5340, 0xffc400, 0xffffff][i % 3], 0, 0, 0, 0, 0, 0, 1, 1.15, 1)); bl.push(SK.part(new THREE.BoxGeometry(2, 1.6, 2), 0xa8703a, 0, -10)); for (const [a, b] of [[1, 1], [-1, 1], [1, -1], [-1, -1]]) bl.push(SK.part(new THREE.CylinderGeometry(.06, .06, 5, 4), 0x6b4a2a, a * 1.4, -7, b * 1.4, b * .3, 0, -a * .3));
    const bgeo = SK.merge(bl); [[150, 62, 150, 1], [330, 85, 30, 1.3], [60, 75, 380, 1.1], [520, 70, 200, 1.5]].forEach(([x, y, z, s], i) => { const m = add(bgeo, vc); m.position.set(x, y, z); m.scale.setScalar(s); let t = i * 2; anim.push(dt => { t += dt; m.position.y = y + Math.sin(t * .5) * 3; m.rotation.y = t * .1; }); });
    const isl = []; for (let i = 0; i < 16; i++) { const a = i / 16 * 6.28 + R() * .3, d = 560 + R() * 150, h = 30 + R() * 65; isl.push(SK.part(new THREE.ConeGeometry(h * 1.6, h, 7), R() > .5 ? 0x5fb98a : 0x4aa587, cx + Math.cos(a) * d, h / 2 - 5, cz + Math.sin(a) * d, 0, R() * 3)); }
    add(SK.merge(isl), lam({ vertexColors: true, flatShading: true }));
    const cl = [[0, 0, 0, 9], [10, -1, 2, 7], [-10, -1, 1, 7], [4, 4, -2, 7], [-5, 3, 3, 6], [18, -3, 0, 4.5], [-17, -3, 0, 4.5]].map(p => SK.part(new THREE.IcosahedronGeometry(p[3], 2), 0xffffff, p[0], p[1], p[2], 0, 0, 0, 1, .7, 1));
    const cs = []; for (let i = 0; i < 22; i++) { const a = R() * 6.28, d = 180 + R() * 480; cs.push({ x: cx + Math.cos(a) * d, y: 105 + R() * 80, z: cz + Math.sin(a) * d, r: R() * 6, s: 1 + R() * 1.6 }); }
    scatter(SK.merge(cl), new THREE.MeshLambertMaterial({ color: 0xffffff, emissive: 0x9fc4d8, fog: false }), cs, false);
  } else {
    /* ===== 야간 도시 ===== */
    const gt = SK.canvasTex(256, 256, (c, w, h) => { c.fillStyle = '#1b1740'; c.fillRect(0, 0, w, h); c.strokeStyle = 'rgba(130,100,255,.35)'; c.lineWidth = 3; c.strokeRect(0, 0, w, h); c.fillStyle = 'rgba(255,255,255,.03)'; c.fillRect(0, 0, w / 2, h / 2); c.fillRect(w / 2, h / 2, w / 2, h / 2); }, true);
    gt.repeat.set(140, 140); const gg = new THREE.PlaneGeometry(1800, 1800); gg.rotateX(-Math.PI / 2);
    add(gg, lam({ map: gt }), false, true).position.set(cx, -.1, cz);
    const w = track.wall, halfC = i => (i % 60) < 30 ? 0x25e0ff : 0xff3fa4;
    for (const s of [-1, 1]) {
      add(ribbon(s * w, 0, s * w, 1.1, 10), lam({ color: 0x4b3a9c, side: THREE.DoubleSide }));
      add(ribbon(s * w, 1.1, s * w, 1.38, 10, i => halfC(i + (s > 0 ? 30 : 0))), bas({ vertexColors: true, side: THREE.DoubleSide }));
      add(ribbon(s * (half + 1.3), .04, s * w, .04, 10), lam({ color: 0x37306e, side: THREE.DoubleSide }), false, true);
    }
    /* 건물: 창문 무늬가 늘어나지 않도록 크기에 맞춰 붙임 */
    const winTex = SK.canvasTex(256, 256, (c, W, H) => { c.fillStyle = '#1c1746'; c.fillRect(0, 0, W, H); const pal = ['#ffd98a', '#ffb65c', '#7fe9ff', '#ff8fd0', '#fff4d6']; for (let x = 0; x < 8; x++) for (let y = 0; y < 8; y++) { c.fillStyle = R() > .52 ? pal[R() * 5 | 0] : '#2b2560'; c.globalAlpha = .55 + R() * .45; c.fillRect(x * 32 + 7, y * 32 + 7, 18, 20); } c.globalAlpha = 1; }, true);
    const geos = [], tops = [], bs = spots(230, w + 15, 210, 1, 1, 21);
    bs.forEach(p => {
      const d = track.distTo(p.x, p.z), bw = 11 + R() * 7, bd = 11 + R() * 7, h = 14 + R() * 26 + (d > 60 ? R() * 60 : 0), g0 = new THREE.BoxGeometry(bw, h, bd), uv = g0.attributes.uv;
      for (let i = 0; i < 16; i++) { const ww = i < 8 ? bd : bw; uv.setXY(i, uv.getX(i) * ww / 18 + p.x, uv.getY(i) * h / 22 + p.z); } for (let i = 8; i < 16; i++) uv.setXY(i, 0, 0); for (let i = 16; i < 24; i++) uv.setXY(i, uv.getX(i) * bw / 18, uv.getY(i) * h / 22);
      g0.translate(0, h / 2, 0); g0.rotateY((R() * 4 | 0) * .4); g0.translate(p.x, 0, p.z); geos.push(g0);
      const nc = [0x25e0ff, 0xff3fa4, 0xffd23f, 0x9d6bff, 0x3dffa8][R() * 5 | 0]; if (R() > .35) tops.push(SK.part(new THREE.BoxGeometry(bw + .6, .7, bd + .6), nc, p.x, h + .2, p.z, 0, 0)); if (R() > .7) tops.push(SK.part(new THREE.CylinderGeometry(.15, .3, 12, 5), nc, p.x, h + 6, p.z));
    });
    add(THREE.mergeGeometries(geos), bas({ map: winTex })); add(SK.merge(tops), vcb);
    /* 가로등 */
    const lamp = SK.merge([SK.part(new THREE.CylinderGeometry(.14, .22, 8, 6), 0x3a2f80, 0, 4), SK.part(new THREE.BoxGeometry(3.6, .2, .3), 0x3a2f80, 1.6, 8, 0)]);
    const glow = SK.merge([SK.part(new THREE.BoxGeometry(1.7, .16, .6), 0xfff0c0, 2.8, 7.85, 0)]);
    const ls = along(30, w + 1.2, (s, sd) => ({})); ls.forEach(p => p.r += Math.PI); // 도로 쪽을 비춤
    scatter(lamp, vc, ls, false); scatter(glow, vcb, ls, false);
    const pool = SK.canvasTex(128, 128, (c, W) => { const q = c.createRadialGradient(64, 64, 0, 64, 64, 64); q.addColorStop(0, 'rgba(255,226,160,.5)'); q.addColorStop(1, 'rgba(255,226,160,0)'); c.fillStyle = q; c.fillRect(0, 0, W, W); });
    const pg = new THREE.PlaneGeometry(17, 17); pg.rotateX(-Math.PI / 2); pg.translate(6, .07, 0);
    scatter(pg, bas({ map: pool, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, polygonOffset: true, polygonOffsetFactor: -3, polygonOffsetUnits: -3 }), ls, false);
    /* 네온 간판 */
    const words = ['번개 라면', '달빛 호텔', '심야 극장', '우주 분식', '별빛 노래방', '드리프트', '새벽 다방', '초코 약국'], ns = along(62, w + 5.5);
    ns.forEach((p, i) => { const col = ['#25e0ff', '#ff4fae', '#ffd23f', '#3dffa8', '#b08bff'][i % 5]; const tx = nsT(words[i % words.length], col); const m = add(new THREE.PlaneGeometry(9, 2.8), bas({ map: tx })); m.position.set(p.x, 5.6 + (i % 3), p.z); m.rotation.y = p.h + Math.PI; add(new THREE.BoxGeometry(9.4, 3.2, .3), lam({ color: 0x120c30 })).position.copy(m.position).add(V(Math.sin(p.h) * .2, 0, Math.cos(p.h) * .2)); g.children[g.children.length - 1].rotation.y = p.h; const pst = add(new THREE.CylinderGeometry(.2, .2, 6, 5), vcPole); pst.position.set(p.x + Math.sin(p.h) * .2, 2.6, p.z + Math.cos(p.h) * .2); });
    /* 도로 위 빛나는 아치 */
    for (let i = 1; i < 7; i++) { const s = track.L * i / 7, m = add(new THREE.TorusGeometry(w + 1, .35, 6, 28, Math.PI), bas({ color: i & 1 ? 0x25e0ff : 0xff3fa4 })); place(m, s, 0, 0); }
    /* 별 */
    const sp = []; for (let i = 0; i < 500; i++) { const a = R() * 6.28, e = .12 + R() * 1.3; sp.push(Math.cos(a) * Math.cos(e) * 850, Math.sin(e) * 850, Math.sin(a) * Math.cos(e) * 850); }
    const sG = new THREE.BufferGeometry(); sG.setAttribute('position', new THREE.Float32BufferAttribute(sp, 3));
    const st = new THREE.Points(sG, new THREE.ShaderMaterial({ transparent: true, depthWrite: false, vertexShader: 'void main(){gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);gl_PointSize=2.5;}', fragmentShader: 'void main(){gl_FragColor=vec4(1.,.95,.9,.8);}' }));
    st.frustumCulled = false; st.renderOrder = -9; g.add(st); anim.push((dt, cam) => st.position.copy(cam.position));
  }
  function nsT(t, col) { return SK.canvasTex(512, 160, (c, W, H) => { c.fillStyle = '#150d38'; c.fillRect(0, 0, W, H); c.strokeStyle = col; c.lineWidth = 8; c.strokeRect(12, 12, W - 24, H - 24); c.font = '82px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.shadowColor = col; c.shadowBlur = 24; c.fillStyle = '#fff'; c.fillText(t, W / 2, H / 2 + 4); c.shadowBlur = 0; c.fillStyle = col; c.globalAlpha = .55; c.fillText(t, W / 2, H / 2 + 4); }); }
  scene.add(g);
  return {
    group: g, sun, night,
    update(dt, cam, f) { for (const a of anim) a(dt, cam); sun.target.position.set(f.x, 0, f.z); sun.position.copy(sun.target.position).add(sunOff); },
    dispose() { scene.remove(g); g.traverse(o => { if (o.geometry) o.geometry.dispose(); if (o.material) { if (o.material.map) o.material.map.dispose(); o.material.dispose(); } if (o.isInstancedMesh) o.dispose(); }); sun.dispose(); },
  };
};
const vcPole = new THREE.MeshLambertMaterial({ color: 0x3a2f80 });
})();

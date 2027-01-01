/* 트랙: 코스 계산(중심선·이탈 판정·노면)과 배경 만들기 (0.1.6 - 7개 트랙) */
(() => {
const U = SK.U;

SK.TRACKS = [
  { id: 'coast', name: '햇살 해안 서킷', sub: '초보자용', half: 11, wall: 0, soft: 13, hard: 27, seed: 7, theme: 'coast',
    pads: [[0.08, 0], [0.24, -3.5], [0.44, 3.2], [0.64, -2.5], [0.85, 0]],
    points: [[0,0],[0,130],[14,235],[74,300],[160,300],[222,240],[250,160],[318,108],[408,92],[462,30],[446,-58],[372,-108],[276,-104],[200,-74],[116,-96],[46,-104],[5,-60]] },
  { id: 'city', name: '네온 시티 서킷', sub: '야간 드리프트', half: 10, wall: 15, soft: 99, hard: 99, seed: 21, night: true, theme: 'city',
    pads: [[0.06, 0], [0.20, 2.8], [0.38, -2.8], [0.55, 0], [0.73, 3.0], [0.90, -2.0]],
    points: [[0,0],[0,150],[24,222],[88,238],[134,190],[134,110],[166,42],[232,34],[272,88],[272,180],[300,252],[372,262],[418,206],[410,120],[352,62],[352,-10],[404,-74],[388,-152],[312,-172],[252,-126],[190,-92],[126,-112],[72,-134],[20,-108]] },
  /* hills: [코스 위치(0~1), 높이m],  jumps: [코스 위치, 길이m, 높이m] */
  { id: 'maple', name: '단풍 고갯길 서킷', sub: '오르막 · 점프', half: 11, wall: 15.5, soft: 99, hard: 99, seed: 33, theme: 'maple',
    pads: [[0.045, 0], [0.30, 3], [0.52, -3], [0.80, 0]],
    hills: [[0, 6], [.07, 6], [.17, 15], [.22, 14], [.36, 33], [.45, 36], [.56, 24], [.62, 26], [.74, 12], [.82, 13], [.93, 4]],
    jumps: [[.075, 14, 1.8], [.575, 14, 1.8]],
    points: [[0,0],[0,150],[22,236],[92,280],[168,248],[198,172],[262,112],[350,122],[420,190],[502,178],[530,98],[500,10],[424,-46],[336,-30],[262,-76],[196,-152],[104,-170],[26,-112]] },

  /* ===== 0.1.6 신규 4종 ===== */
  { id: 'glacier', name: '설원 빙하 서킷', sub: '빙판 · 얼음 동굴', half: 11, wall: 15.5, soft: 99, hard: 99, seed: 45, theme: 'glacier',
    pads: [[0.05, 0], [0.28, -3.5], [0.46, 3.2], [0.65, -3], [0.83, 2.6]],
    surfaces: [[0.15, 0.42, 'ice'], [0.60, 0.87, 'ice']],
    hills: [[0, 4], [.08, 4], [.18, 10], [.28, 12], [.40, 8], [.50, 9], [.58, 13], [.70, 7], [.82, 6], [.92, 3]],
    jumps: [[.50, 14, 1.9]],
    points: [[0,0],[0,140],[20,225],[85,268],[158,240],[188,168],[240,112],[318,102],[392,158],[468,168],[512,104],[488,26],[420,-28],[340,-18],[272,-64],[214,-136],[128,-172],[40,-128]] },
  { id: 'desert', name: '사막 오아시스 서킷', sub: '모래 · 사구 점프', half: 11, wall: 15.5, soft: 99, hard: 99, seed: 57, theme: 'desert',
    pads: [[0.05, 0], [0.26, -3.4], [0.45, 3.0], [0.62, -3.0], [0.84, 2.8]],
    surfaces: [[0.20, 0.36, 'sand'], [0.54, 0.70, 'sand']],
    hills: [[0, 2], [.10, 3], [.24, 9], [.32, 4], [.44, 6], [.58, 11], [.66, 5], [.80, 8], [.90, 3]],
    jumps: [[.29, 14, 1.6], [.63, 14, 1.6]],
    points: [[0,0],[0,150],[28,238],[102,286],[182,262],[226,192],[296,148],[374,172],[444,138],[472,60],[434,-8],[360,-46],[288,-86],[244,-158],[160,-196],[70,-178],[14,-106]] },
  { id: 'sky', name: '구름 하늘길 서킷', sub: '구름 · 낙하 주의', half: 10.5, wall: 0, soft: 99, hard: 2.4, seed: 69, theme: 'sky', surface: 'cloud',
    pads: [[0.08, 0], [0.25, -3], [0.42, 0], [0.60, 3], [0.78, 0]],
    hills: [[0, 2], [.12, 4], [.30, 6], [.42, 3], [.56, 5], [.72, 7], [.86, 3]],
    jumps: [[.34, 14, 2.0], [.74, 14, 2.0]],
    points: [[0,0],[0,140],[18,224],[80,268],[150,252],[190,190],[256,150],[332,166],[404,142],[448,74],[424,4],[356,-36],[280,-50],[220,-102],[180,-172],[104,-200],[32,-158]] },
  { id: 'volcano', name: '용암 화산 서킷', sub: '간헐천 · 좁은 다리', half: 11, wall: 15.5, soft: 99, hard: 99, seed: 81, theme: 'volcano',
    pads: [[0.05, 0], [0.24, -3.2], [0.44, 0], [0.70, 3.0], [0.88, -2.6]],
    surfaces: [[0.30, 0.42, 'lava']],
    narrow: [[0.56, 0.66, 6.8]],
    geysers: [[0.18, -3.2], [0.25, 3.4], [0.46, -2.6], [0.47, 2.8], [0.73, 0], [0.80, -3.4], [0.86, 3.2]],
    hills: [[0, 3], [.10, 4], [.25, 10], [.40, 8], [.50, 6], [.60, 7], [.78, 12], [.90, 5]],
    jumps: [[.44, 12, 1.4]],
    points: [[0,0],[0,150],[26,238],[92,284],[172,270],[216,206],[276,170],[350,186],[424,168],[468,104],[456,28],[396,-24],[330,-40],[280,-92],[252,-170],[178,-208],[100,-196],[44,-146]] },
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
  /* 높이: hills가 있는 트랙에서만 사용. 나머지는 언제나 0 */
  const hl = def.hills; t.hilly = !!hl;
  const hillAt = f => { let i = hl.length - 1; for (let q = 0; q < hl.length; q++) if (hl[q][0] <= f) i = q; const a = hl[i], b = hl[(i + 1) % hl.length], w = (b[0] - a[0] + 1) % 1, u = (f - a[0]) / w; return a[1] + (b[1] - a[1]) * (.5 - .5 * Math.cos(Math.PI * u)); };
  t.y = t.px.map((_, i) => hl ? hillAt(i / N) : 0);
  t.jumps = (def.jumps || []).map(([f, len, h]) => ({ s: f * L, len, h }));
  t.base = s => { if (!hl) return 0; const f = t.wrap(s) / t.ds, i = Math.floor(f) % N; return U.lerp(t.y[i], t.y[(i + 1) % N], f - Math.floor(f)); };
  t.ground = s => { let y = t.base(s); for (const j of t.jumps) { const a = t.wrap(s - j.s); if (a < j.len) y += j.h * Math.pow(a / j.len, 1.5); } return y; };
  t.slope = s => hl ? (t.base(s + 2) - t.base(s - 2)) / 4 : 0;
  /* 거리 s, 옆 위치 lat(+오른쪽) → 좌표 */
  t.at = (s, lat, out = {}) => {
    const f = t.wrap(s) / t.ds, i = Math.floor(f) % N, j = (i + 1) % N, u = f - Math.floor(f);
    const tx = U.lerp(t.tx[i], t.tx[j], u), tz = U.lerp(t.tz[i], t.tz[j], u);
    out.x = U.lerp(t.px[i], t.px[j], u) - tz * lat; out.z = U.lerp(t.pz[i], t.pz[j], u) + tx * lat;
    out.y = U.lerp(t.y[i], t.y[j], u); out.h = Math.atan2(tx, tz); return out;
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
    return { s, lat, x: p.x, y: p.y, z: p.z, h: p.h, pitch: -Math.atan(t.slope(s)), w: 4.8, len: 8.5 };
  });

  /* ---------- 0.1.6: 노면(표면) 구간 ---------- */
  t.surfZones = (def.surfaces || []).map(([f0, f1, type]) => ({ s0: f0 * L, s1: f1 * L, type }));
  t.baseSurf = def.surface || 'asphalt';
  t.surfAt = s => { const zs = t.surfZones; if (zs.length) { const w = t.wrap(s); for (const z of zs) if (w >= z.s0 && w <= z.s1) return z.type; } return t.baseSurf; };
  /* 좁은 구간(용암 다리) */
  t.narrowZones = (def.narrow || []).map(([f0, f1, w]) => ({ s0: f0 * L, s1: f1 * L, w }));
  t.narrowAt = s => { const zs = t.narrowZones; if (!zs.length) return null; const w = t.wrap(s); for (const z of zs) if (w >= z.s0 && w <= z.s1) return z; return null; };
  t.limitAt = s => { const z = t.narrowAt(s); return z ? z.w - 1.1 : (t.wall || 0) - 1.2; };
  /* 용암 간헐천 */
  const GM = SK.CFG.MODE.geyser;
  t.geysers = (def.geysers || []).map(([fr, lat]) => {
    const s = t.wrap(fr * L), p = t.at(s, lat);
    return { s, lat, x: p.x, y: t.ground(s), z: p.z, h: p.h, period: GM.period * (0.9 + 0.2 * ((fr * 37) % 1)), phase: (fr * 91.7) % GM.period };
  });
  t.geyserState = (gs, time) => {
    const P = GM, per = gs.period || P.period, tt = ((time + gs.phase) % per + per) % per;
    const ws = per - P.warn - P.erupt;
    if (tt < ws) return { st: 0, k: 0 };
    if (tt < per - P.erupt) return { st: 1, k: (tt - ws) / P.warn };
    return { st: 2, k: (tt - (per - P.erupt)) / P.erupt };
  };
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

/* ---------- 트랙별 하늘·빛·안개 색 ---------- */
const THEMES = {
  coast:   { top: 0x1487e8, mid: 0x7fd4ff, low: 0xfff1cf, fog: 0xbfeaff, fogN: 220, fogF: 880, sunDir: [.55, .5, .6], star: 0xfffbe0, night: 0, hSky: 0xe4f5ff, hGnd: 0xdcc58d, hI: 1.95, sunC: 0xfff1d0, sunI: 2.65, sunOff: [60, 100, 45], roadBase: '#5d6675', patch: ['255,255,255', '0,0,0'], line: '#ffffff', center: '#ffe08a', trunks: [0x1c1746, 0x9f8a84], curb: [0xff5340, 0xffffff], curbNight: false, pole: 0xffc400, post: 0xff5340 },
  city:    { top: 0x0b0a2a, mid: 0x3a1a6b, low: 0xc2418f, fog: 0x2a1552, fogN: 120, fogF: 620, sunDir: [-.5, .42, .6], star: 0xfff0d0, night: 1, hSky: 0x9a8cff, hGnd: 0x4a2a70, hI: 3.0, sunC: 0xc9b8ff, sunI: 1.55, sunOff: [-45, 100, 45], roadBase: '#2b2a45', patch: ['255,255,255', '0,0,0'], line: '#4be3ff', center: '#ffd166', curb: [0xff3fa4, 0x3b2d78], curbNight: true, pole: 0x5b45c9, post: 0x25e0ff },
  maple:   { top: 0x3a7fd0, mid: 0xffc79a, low: 0xffe9c4, fog: 0xffd9b0, fogN: 160, fogF: 780, sunDir: [.55, .27, .6], star: 0xfffbe0, night: 0, hSky: 0xfff0e2, hGnd: 0xd59a62, hI: 1.95, sunC: 0xffe2ae, sunI: 2.65, sunOff: [60, 100, 45], roadBase: '#6a5f63', patch: ['255,255,255', '0,0,0'], line: '#ffffff', center: '#ffe08a', curb: [0xd8342a, 0xfff3dc], curbNight: false, pole: 0xc8322b, post: 0xd8342a },
  glacier: { top: 0x2b6fd8, mid: 0x9fdcff, low: 0xf4fbff, fog: 0xd8f1ff, fogN: 150, fogF: 820, sunDir: [.45, .5, .55], star: 0xffffff, night: 0, hSky: 0xffffff, hGnd: 0xbdd9f0, hI: 2.1, sunC: 0xffffff, sunI: 2.45, sunOff: [55, 95, 40], roadBase: '#7fa9cf', patch: ['255,255,255', '30,70,120'], line: '#ffffff', center: '#d8f4ff', curb: [0x2f7bff, 0xffffff], curbNight: false, pole: 0x2f7bff, post: 0x2f7bff },
  desert:  { top: 0x2f86d8, mid: 0xffd08a, low: 0xfff0c8, fog: 0xffdfa8, fogN: 160, fogF: 820, sunDir: [.65, .55, .4], star: 0xfff3c0, night: 0, hSky: 0xfff4dc, hGnd: 0xd9a45e, hI: 2.0, sunC: 0xfff0c0, sunI: 2.9, sunOff: [60, 100, 35], roadBase: '#6b6158', patch: ['255,220,150', '40,24,10'], line: '#ffe9a8', center: '#fff3c4', curb: [0xffd23f, 0xffffff], curbNight: false, pole: 0xc98b3c, post: 0xff8a1f },
  sky:     { top: 0x1f8cff, mid: 0x9fdcff, low: 0xfff6fb, fog: 0xdff1ff, fogN: 200, fogF: 900, sunDir: [.5, .6, .5], star: 0xffffff, night: 0, hSky: 0xffffff, hGnd: 0xcfe6ff, hI: 1.95, sunC: 0xfff8e0, sunI: 2.2, sunOff: [50, 100, 40], roadBase: '#e3eefb', patch: ['190,220,255', '255,255,255'], line: '#9fd0ff', center: '#ffd1ec', curb: [0xff9ad5, 0xffffff], curbNight: false, pole: 0xff9ad5, post: 0x7f8fff },
  volcano: { top: 0x120a1e, mid: 0x5a1b2e, low: 0xff7a3a, fog: 0x3a1418, fogN: 110, fogF: 640, sunDir: [-.4, .35, .5], star: 0xffd0a0, night: 1, hSky: 0xffb48a, hGnd: 0x4a2030, hI: 1.9, sunC: 0xffb070, sunI: 2.0, sunOff: [-40, 100, 50], roadBase: '#3a3138', patch: ['255,120,40', '0,0,0'], line: '#ff9a3c', center: '#ff7a2a', curb: [0xff6a1a, 0x241a20], curbNight: true, pole: 0xff6a1a, post: 0xff6a1a },
};

/* ---------- 배경 만들기 ---------- */
SK.buildWorld = (track, scene) => {
  const g = new THREE.Group(), def = track.def, theme = def.theme || (def.night ? 'city' : 'coast'), TH = THEMES[theme] || THEMES.coast;
  const night = !!TH.night, R = U.rng(def.seed), { N, half } = track;
  const box = track.box, cx = (box.x0 + box.x1) / 2, cz = (box.z0 + box.z1) / 2, anim = [];
  const lam = o => new THREE.MeshLambertMaterial(o), bas = o => new THREE.MeshBasicMaterial(o);
  const add = (geo, mat, cast, recv) => { const m = new THREE.Mesh(geo, mat); m.castShadow = !!cast; m.receiveShadow = !!recv; g.add(m); return m; };

  /* 트랙을 따라가는 띠 */
  const ribbon = (a, ya, b, yb, vRep, colorAt) => {
    const pos = [], uv = [], col = [], idx = []; if (Math.abs(ya - yb) < .3 && a > b) { [a, b] = [b, a]; [ya, yb] = [yb, ya]; } // 윗면이 항상 위를 보게
    for (let i = 0; i <= N; i++) {
      const j = i % N, rx = -track.tz[j], rz = track.tx[j];
      pos.push(track.px[j] + rx * a, track.y[j] + ya, track.pz[j] + rz * a, track.px[j] + rx * b, track.y[j] + yb, track.pz[j] + rz * b);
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
  /* 코스 일부 구간(s0~s1)만 옆으로 이어 붙이는 띠 (노면·용암·지름길 표현) */
  const stripGeo = (s0, s1, latA, latB, ya, yb) => {
    const steps = Math.max(2, Math.round((s1 - s0) / track.ds));
    const pos = [], nor = [], uv = [], idx = [];
    for (let q = 0; q <= steps; q++) {
      const s = s0 + (s1 - s0) * q / steps, a = track.at(s, latA), b = track.at(s, latB);
      pos.push(a.x, a.y + ya, a.z, b.x, b.y + yb, b.z); nor.push(0, 1, 0, 0, 1, 0); uv.push(0, q * .35, 1, q * .35);
      if (q < steps) { const k = q * 2; idx.push(k, k + 1, k + 2, k + 1, k + 3, k + 2); }
    }
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); geo.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3)); geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); geo.setIndex(idx);
    return geo;
  };

  /* 하늘 */
  const top = TH.top, mid = TH.mid, low = TH.low, fogC = TH.fog;
  const sunDir = V(TH.sunDir[0], TH.sunDir[1], TH.sunDir[2]).normalize();
  const sky = add(new THREE.SphereGeometry(900, 24, 16), new THREE.ShaderMaterial({
    side: THREE.BackSide, depthWrite: false, fog: false,
    uniforms: { a: { value: new THREE.Color(top) }, b: { value: new THREE.Color(mid) }, c: { value: new THREE.Color(low) }, s: { value: sunDir }, sc: { value: new THREE.Color(TH.star) }, n: { value: TH.night } },
    vertexShader: 'varying vec3 d;void main(){d=normalize(position);gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader: `varying vec3 d;uniform vec3 a,b,c,s,sc;uniform float n;void main(){vec3 v=normalize(d);float h=max(v.y,0.);
      vec3 col=mix(c,b,smoothstep(0.,.17,h));col=mix(col,a,smoothstep(.12,.62,h));float m=dot(v,s);
      col=mix(col,sc,smoothstep(mix(.9955,.9965,n),mix(.9965,.997,n),m));col+=sc*pow(max(m,0.),mix(60.,90.,n))*.35;gl_FragColor=vec4(col,1.);
      #include <colorspace_fragment>
      }` }));
  sky.frustumCulled = false; sky.renderOrder = -10; anim.push((dt, cam) => sky.position.copy(cam.position));
  scene.fog = new THREE.Fog(fogC, TH.fogN, TH.fogF);
  scene.background = new THREE.Color(fogC);

  /* 빛 */
  g.add(new THREE.HemisphereLight(TH.hSky, TH.hGnd, TH.hI));
  const sun = new THREE.DirectionalLight(TH.sunC, TH.sunI);
  sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024); sun.shadow.bias = -.0006; sun.shadow.normalBias = .05;
  Object.assign(sun.shadow.camera, { left: -48, right: 48, top: 48, bottom: -48, near: 10, far: 260 });
  const sunOff = V(TH.sunOff[0], TH.sunOff[1], TH.sunOff[2]); g.add(sun, sun.target);
  /* 카트 광택 재질에 넘길 빛 값 */
  const light = (() => {
    const sc = new THREE.Color(TH.sunC).multiplyScalar(TH.sunI * .42), hs = new THREE.Color(TH.hSky), hg = new THREE.Color(TH.hGnd), amb = new THREE.Color().addColors(hs, hg).multiplyScalar(.5 * TH.hI * .34), sp = new THREE.Color(TH.star).lerp(new THREE.Color(0xffffff), .5).multiplyScalar(.95);
    return { dir: sunOff.clone().normalize().toArray(), sun: [sc.r, sc.g, sc.b], amb: [amb.r, amb.g, amb.b], spec: [sp.r, sp.g, sp.b], fog: new THREE.Color(fogC).toArray(), fogN: TH.fogN, fogF: TH.fogF };
  })();

  /* 도로 */
  const road = SK.canvasTex(256, 512, (c, w, h) => {
    c.fillStyle = TH.roadBase; c.fillRect(0, 0, w, h);
    for (let i = 0; i < 2600; i++) { c.fillStyle = `rgba(${R() > .5 ? TH.patch[0] : TH.patch[1]},${R() * .06})`; c.fillRect(R() * w, R() * h, 2 + R() * 3, 2 + R() * 6); }
    c.fillStyle = night ? 'rgba(90,70,170,.18)' : 'rgba(30,36,50,.13)'; c.fillRect(w * .2, 0, w * .16, h); c.fillRect(w * .64, 0, w * .16, h);
    c.fillStyle = TH.line; c.fillRect(w * .025, 0, 6, h); c.fillRect(w * .975 - 6, 0, 6, h);
    c.fillStyle = TH.center; c.fillRect(w / 2 - 3, h * .1, 6, h * .32); c.fillRect(w / 2 - 3, h * .6, 6, h * .32);
  }, true);
  add(ribbon(-half, 0, half, 0, 24), lam({ map: road, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1 }), false, true);
  const curbC = TH.curb;
  const curbM = (TH.curbNight ? bas : lam)({ vertexColors: true, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 });
  for (const s of [-1, 1]) add(ribbon(s * half, .05, s * (half + 1.3), .1, 10, i => curbC[(i >> 1) & 1]), curbM, false, !night);

  /* 출발선과 출발문 */
  const line = SK.canvasTex(256, 64, (c, w, h) => { for (let x = 0; x < 16; x++) for (let y = 0; y < 4; y++) { c.fillStyle = (x + y) & 1 ? '#fff' : '#16203a'; c.fillRect(x * 16, y * 16, 16, 16); } });
  const place = (m, s, lat, y, turn = 0) => { const p = track.at(s, lat); m.position.set(p.x, p.y + y, p.z); m.rotation.y = p.h + turn; return m; };
  const lg = new THREE.PlaneGeometry(half * 2, 5); lg.rotateX(-Math.PI / 2);
  place(add(lg, lam({ map: line, polygonOffset: true, polygonOffsetFactor: -4, polygonOffsetUnits: -4 }), false, true), 0, 0, .04);
  const pole = TH.pole;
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
      m.rotation.order = 'YXZ'; m.position.set(pd.x, pd.y + (track.hilly ? .14 : .08), pd.z); m.rotation.set(pd.pitch, pd.h, 0);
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
    list.forEach((i, n) => { const p = track.at(i * track.ds, dir * off); o.position.set(p.x, p.y + 2.3, p.z); o.rotation.y = p.h + Math.PI + dir * .35; o.updateMatrix(); im.setMatrixAt(n, o.matrix); });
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
  const ico = (r, d = 1) => new THREE.IcosahedronGeometry(r, d);

  /* 속도감: 길 바로 옆을 스쳐 지나가는 낮은 기둥 (눈으로만 보이고 부딪히지 않음) */
  {
    const step = 9, n = Math.floor(track.L / step) * 2, o = new THREE.Object3D(), c1 = TH.post;
    const im = new THREE.InstancedMesh(SK.merge([SK.part(new THREE.BoxGeometry(.2, .95, .2), night ? 0x4b3a9c : 0xffffff, 0, .47), SK.part(new THREE.BoxGeometry(.24, .26, .24), c1, 0, .84)]), (night ? bas : lam)({ vertexColors: true }), n);
    for (let i = 0; i < n; i++) { const p = track.at((i >> 1) * step, (i & 1 ? 1 : -1) * (half + 2)); o.position.set(p.x, p.y, p.z); o.rotation.y = p.h; o.updateMatrix(); im.setMatrixAt(i, o.matrix); }
    im.frustumCulled = false; g.add(im);
  }
  /* 공용 점프대 (신규 트랙) */
  const buildJumpRamp = (j, bodyCol, edgeCol, txt, txtBg) => {
    const pp = [], uv = [], ix = [], n = 12; for (let i = 0; i <= n; i++) { const s = j.s + j.len * Math.min(i / n, .9995); for (const sd of [-1, 1]) { const p = track.at(s, sd * (half + 1.2)); pp.push(p.x, track.ground(s) + .07, p.z); uv.push(sd > 0 ? 3 : 0, i / n * 2); } if (i < n) { const q = i * 2; ix.push(q, q + 1, q + 2, q + 1, q + 3, q + 2); } }
    const b = pp.length / 3, e = j.s + j.len * .9995; for (const sd of [-1, 1]) { const p = track.at(e, sd * (half + 1.2)); pp.push(p.x, track.ground(e) + .07, p.z, p.x, track.base(e), p.z); uv.push(0, 0, 0, 0); } ix.push(b, b + 1, b + 2, b + 2, b + 1, b + 3);
    for (const sd of [0, 1]) for (let i = 0; i < n; i++) { const a = i * 2 + sd, d = a + 2, m = pp.length / 3, s1 = j.s + j.len * i / n, s2 = j.s + j.len * (i + 1) / n, l = (sd ? 1 : -1) * (half + 1.2), p1 = track.at(s1, l), p2 = track.at(s2, l); pp.push(p1.x, track.base(s1), p1.z, p2.x, track.base(s2), p2.z); uv.push(0, 0, 0, 0); ix.push(a, m, d, d, m, m + 1); }
    const jg = new THREE.BufferGeometry(); jg.setAttribute('position', new THREE.Float32BufferAttribute(pp, 3)); jg.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); jg.setIndex(ix); jg.computeVertexNormals();
    const jt = SK.canvasTex(128, 128, (c, W) => { c.fillStyle = bodyCol; c.fillRect(0, 0, W, W); c.fillStyle = edgeCol; c.beginPath(); c.moveTo(64, 20); c.lineTo(118, 74); c.lineTo(118, 108); c.lineTo(64, 54); c.lineTo(10, 108); c.lineTo(10, 74); c.closePath(); c.fill(); }, true); add(jg, lam({ map: jt, side: THREE.DoubleSide }), true, true);
    const ban = SK.canvasTex(512, 128, (c, W, h) => { c.fillStyle = txtBg; c.fillRect(0, 0, W, h); c.fillStyle = '#fff'; c.font = '84px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText(txt, W / 2, h / 2 + 4); });
    for (const sd of [-1, 1]) place(add(new THREE.PlaneGeometry(6, 1.5), bas({ map: ban, side: THREE.DoubleSide })), j.s - 26, sd * (half + 4.2), 3.2, Math.PI);
  };
  /* 먼 구름 뭉치 */
  const cloudPuff = col => { const cl = [[0, 0, 0, 9], [10, -1, 2, 7], [-10, -1, 1, 7], [4, 4, -2, 7], [-5, 3, 3, 6], [18, -3, 0, 4.5], [-17, -3, 0, 4.5], [0, -4, 5, 5]].map(p => SK.part(ico(p[3], 2), col, p[0], p[1], p[2], 0, 0, 0, 1, .68, 1)); return SK.merge(cl); };
  /* 옆으로 빠지는 눈/모래 길 (장식) */
  const sideTrail = (f0, f1, out, width, color, yAdd = .05) => {
    const pos = [], nor = [], idx = [], steps = 26, LA = g.userData.landAt;
    for (let q = 0; q <= steps; q++) { const u = q / steps, s = (f0 + (f1 - f0) * u) * track.L, lat = half + 2 + out * Math.sin(Math.PI * u); const a = track.at(s, lat - width / 2), b = track.at(s, lat + width / 2); const ya = LA ? LA(a.x, a.z) + yAdd + .12 : track.ground(s) + yAdd; pos.push(a.x, ya, a.z, b.x, ya, b.z); nor.push(0, 1, 0, 0, 1, 0); if (q < steps) { const k = q * 2; idx.push(k, k + 1, k + 2, k + 1, k + 3, k + 2); } }
    const geo = new THREE.BufferGeometry(); geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); geo.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3)); geo.setIndex(idx);
    return add(geo, lam({ color, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1 }), false, true);
  };

  /* ===== 트랙별 소품 ===== */
  if (theme === 'maple') buildMaple();
  else if (theme === 'coast') buildCoast();
  else if (theme === 'city') buildCity();
  else if (theme === 'glacier') buildGlacier();
  else if (theme === 'desert') buildDesert();
  else if (theme === 'sky') buildSky();
  else if (theme === 'volcano') buildVolcano();

  /* ===== 공통: 노면 구간 색 · 좁은 다리 · 간헐천 ===== */
  const lavaTex = SK.canvasTex(128, 256, (c, W, H) => {
    c.fillStyle = '#ff5a12'; c.fillRect(0, 0, W, H);
    for (let i = 0; i < 26; i++) { const y = R() * H; c.strokeStyle = `rgba(${R() > .5 ? '255,220,110' : '90,20,8'},${.25 + R() * .35})`; c.lineWidth = 3 + R() * 7; c.beginPath(); c.moveTo(R() * W, y); c.bezierCurveTo(R() * W, y + (R() - .5) * 50, R() * W, y + (R() - .5) * 50, R() * W, y + (R() - .5) * 40); c.stroke(); }
    for (let i = 0; i < 22; i++) { c.fillStyle = 'rgba(50,16,10,.45)'; c.beginPath(); c.ellipse(R() * W, R() * H, 4 + R() * 14, 3 + R() * 8, R() * 3, 0, 7); c.fill(); }
  }, true); lavaTex.repeat.set(2, 1);
  anim.push(dt => { lavaTex.offset.y -= dt * .45; });
  const surfMat = {
    ice: lam({ color: 0xbfe8ff, transparent: true, opacity: .72, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 }),
    sand: lam({ color: 0xe2b163, transparent: true, opacity: .86, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 }),
    cloud: lam({ color: 0xffffff, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 }),
    lava: bas({ map: lavaTex, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -3, polygonOffsetUnits: -3 }),
  };
  for (const z of track.surfZones) { if (!surfMat[z.type]) continue; add(stripGeo(z.s0, z.s1, -half + .5, half - .5, .06, .06), surfMat[z.type], false, z.type !== 'lava'); }
  /* 좁은 용암 다리: 양옆을 용암이 덮고 암석 난간이 길을 좁힘 */
  if (track.narrowZones.length) {
    const rockM = lam({ color: 0x2a2026 }), railGeo = SK.merge([SK.part(new THREE.BoxGeometry(1.1, 2.2, 3.2), 0x2a2026, 0, 1.1), SK.part(new THREE.BoxGeometry(.7, .5, 2.2), 0xff6a1a, 0, 2.4)]);
    for (const nz of track.narrowZones) {
      for (const sd of [-1, 1]) {
        add(stripGeo(nz.s0, nz.s1, sd * (nz.w + .1), sd * (half + 4), .08, .08), surfMat.lava, false, false);
        const cnt = Math.max(2, Math.round((nz.s1 - nz.s0) / 6));
        for (let i = 0; i <= cnt; i++) { const s = nz.s0 + (nz.s1 - nz.s0) * i / cnt, p = track.at(s, sd * (nz.w + .55)); const m = add(railGeo, rockM, true); m.position.set(p.x, p.y, p.z); m.rotation.y = p.h; }
      }
      /* 다리 입구 표지 */
      for (const sd of [-1, 1]) place(add(new THREE.PlaneGeometry(7, 1.8), bas({ color: 0xff8a2a, side: THREE.DoubleSide })), nz.s0 - 8, sd * (half + 2.5), 3.4, Math.PI);
    }
  }
  /* 용암 간헐천: 경고 링 → 분출 기둥 */
  const geyserVis = [];
  if (track.geysers.length) {
    const ringGeo = new THREE.RingGeometry(1.5, 3.0, 26); ringGeo.rotateX(-Math.PI / 2);
    const colGeo = new THREE.ConeGeometry(2.1, 10, 12, 1, true); const coreGeo = new THREE.ConeGeometry(1.0, 12, 10, 1, true);
    for (const gs of track.geysers) {
      const grp = new THREE.Group(); grp.position.set(gs.x, gs.y, gs.z); g.add(grp);
      const base = new THREE.Mesh(new THREE.CylinderGeometry(1.6, 2.3, .45, 10), lam({ color: 0x241b20 })); base.position.y = .18; grp.add(base);
      const ring = new THREE.Mesh(ringGeo, bas({ color: 0xffb347, transparent: true, opacity: .7, side: THREE.DoubleSide, depthWrite: false, blending: THREE.AdditiveBlending, fog: false })); ring.position.y = .5; ring.visible = false; grp.add(ring);
      const col = new THREE.Mesh(colGeo, bas({ color: 0xff8a24, transparent: true, opacity: .78, side: THREE.DoubleSide, depthWrite: false, blending: THREE.AdditiveBlending, fog: false })); col.visible = false; grp.add(col);
      const core = new THREE.Mesh(coreGeo, bas({ color: 0xfff0a8, transparent: true, opacity: .9, side: THREE.DoubleSide, depthWrite: false, blending: THREE.AdditiveBlending, fog: false })); core.visible = false; grp.add(core);
      geyserVis.push({ gs, ring, col, core });
    }
  }

  /* ================= 트랙별 배경 함수 ================= */
  function buildCoast() {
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
    const cl = cloudPuff(0xffffff), cs = []; for (let i = 0; i < 22; i++) { const a = R() * 6.28, d = 180 + R() * 480; cs.push({ x: cx + Math.cos(a) * d, y: 105 + R() * 80, z: cz + Math.sin(a) * d, r: R() * 6, s: 1 + R() * 1.6 }); }
    scatter(cl, new THREE.MeshLambertMaterial({ color: 0xffffff, emissive: 0x9fc4d8, fog: false }), cs, false);
  }

  function buildCity() {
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

  function buildMaple() {
    const w = track.wall, flat = o => lam(Object.assign({ vertexColors: true, flatShading: true }, o)), noise = (x, z) => Math.sin(x * .021 + 1.3) * Math.cos(z * .018 - .7) + .5 * Math.sin(x * .047 + z * .039) + .25 * Math.sin(x * .11 - z * .09);
    /* 땅 높이: 길 옆은 길 높이에 맞추고, 멀어질수록 골짜기와 산이 됨 */
    const H = (x, z) => {
      let wy = 0, ws = 0, bd = 1e9; for (let i = 0; i < N; i += 3) { const a = x - track.px[i], b = z - track.pz[i], d = a * a + b * b, q = 1 / Math.pow(d + 30, 3); wy += track.y[i] * q; ws += q; if (d < bd) bd = d; }
      const d = Math.sqrt(bd), u = Math.max(0, d - w - 20), n = noise(x, z); return wy / ws - 1.6 + Math.min(u, 60) * n * .24 + Math.pow(U.clamp(u - 70, 0, 190) / 100, 1.25) * (24 + 15 * n);
    };
    const S = 13, x0 = box.x0 - 420, z0 = box.z0 - 420, nx = Math.ceil((box.x1 - box.x0 + 840) / S), nz = Math.ceil((box.z1 - box.z0 + 840) / S), hs = new Float32Array((nx + 1) * (nz + 1));
    for (let j = 0; j <= nz; j++) for (let i = 0; i <= nx; i++) hs[j * (nx + 1) + i] = H(x0 + i * S, z0 + j * S);
    const pos = [], col = [], c = new THREE.Color(), pal = [0xb9a04a, 0xc98b3c, 0x9aa04e, 0xd9823a].map(q => new THREE.Color(q)), far = [0xc8553a, 0xd97b35, 0xa8743f, 0x8a8f52].map(q => new THREE.Color(q)), rock = new THREE.Color(0x9a8a84);
    const vtx = (i, j) => [x0 + i * S, hs[j * (nx + 1) + i], z0 + j * S];
    for (let j = 0; j < nz; j++) for (let i = 0; i < nx; i++) for (const tri of [[[i, j], [i, j + 1], [i + 1, j]], [[i + 1, j], [i, j + 1], [i + 1, j + 1]]]) {
      const v = tri.map(q => vtx(...q)), hi = Math.max(v[0][1], v[1][1], v[2][1]), lo = Math.min(v[0][1], v[1][1], v[2][1]); c.copy((hi > 44 ? far : pal)[R() * 4 | 0]); if (hi - lo > 10) c.lerp(rock, .5); c.multiplyScalar(.93 + R() * .14);
      for (const q of v) { pos.push(...q); col.push(c.r, c.g, c.b); }
    }
    const tg = new THREE.BufferGeometry(); tg.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); tg.setAttribute('color', new THREE.Float32BufferAttribute(col, 3)); tg.computeVertexNormals(); add(tg, flat(), false, true);
    g.userData.landAt = (x, z) => { const fx = (x - x0) / S, fz = (z - z0) / S, i = Math.floor(fx), j = Math.floor(fz), u = fx - i, v = fz - j, q = (a, b) => hs[b * (nx + 1) + a]; return u + v < 1 ? q(i, j) + (q(i + 1, j) - q(i, j)) * u + (q(i, j + 1) - q(i, j)) * v : q(i + 1, j + 1) + (q(i, j + 1) - q(i + 1, j + 1)) * (1 - u) + (q(i + 1, j) - q(i + 1, j + 1)) * (1 - v); };
    const land = g.userData.landAt, onLand = a => a.map(p => Object.assign(p, { y: land(p.x, p.z) - .15 }));
    /* 길가 흙길, 기와 담장, 담 밖 비탈 */
    for (const s of [-1, 1]) {
      add(ribbon(s * (half + 1.3), .04, s * w, .04, 10), lam({ color: 0xc79a62, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * w, 0, s * w, 1.15, 10, i => i % 3 ? 0xe9d9bd : 0xd8c4a2), lam({ vertexColors: true, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * (w - .35), 1.12, s * (w + .5), 1.38, 10, i => i & 1 ? 0x3d4250 : 0x4b5162), lam({ vertexColors: true, side: THREE.DoubleSide }));
      add(ribbon(s * (w + .5), 1.38, s * (w + 1.3), 1.12, 10, i => i & 1 ? 0x343845 : 0x424757), lam({ vertexColors: true, side: THREE.DoubleSide }));
      add(ribbon(s * (w + 1), 1.2, s * (w + 5), -5, 10), lam({ color: 0xa97f45, side: THREE.DoubleSide }));
    }
    /* 점프대 */
    for (const j of track.jumps) {
      const pp = [], uv = [], ix = [], n = 12; for (let i = 0; i <= n; i++) { const s = j.s + j.len * Math.min(i / n, .9995); for (const sd of [-1, 1]) { const p = track.at(s, sd * (half + 1.2)); pp.push(p.x, track.ground(s) + .07, p.z); uv.push(sd > 0 ? 3 : 0, i / n * 2); } if (i < n) { const q = i * 2; ix.push(q, q + 1, q + 2, q + 1, q + 3, q + 2); } }
      const b = pp.length / 3, e = j.s + j.len * .9995; for (const sd of [-1, 1]) { const p = track.at(e, sd * (half + 1.2)); pp.push(p.x, track.ground(e) + .07, p.z, p.x, track.base(e), p.z); uv.push(0, 0, 0, 0); } ix.push(b, b + 1, b + 2, b + 2, b + 1, b + 3);
      for (const sd of [0, 1]) for (let i = 0; i < n; i++) { const a = i * 2 + sd, d = a + 2, m = pp.length / 3, s1 = j.s + j.len * i / n, s2 = j.s + j.len * (i + 1) / n, l = (sd ? 1 : -1) * (half + 1.2), p1 = track.at(s1, l), p2 = track.at(s2, l); pp.push(p1.x, track.base(s1), p1.z, p2.x, track.base(s2), p2.z); uv.push(0, 0, 0, 0); ix.push(a, m, d, d, m, m + 1); }
      const jg = new THREE.BufferGeometry(); jg.setAttribute('position', new THREE.Float32BufferAttribute(pp, 3)); jg.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); jg.setIndex(ix); jg.computeVertexNormals();
      const jt = SK.canvasTex(128, 128, (c, W) => { c.fillStyle = '#f4b62c'; c.fillRect(0, 0, W, W); c.fillStyle = '#c8322b'; c.beginPath(); c.moveTo(64, 20); c.lineTo(118, 74); c.lineTo(118, 108); c.lineTo(64, 54); c.lineTo(10, 108); c.lineTo(10, 74); c.closePath(); c.fill(); }, true); add(jg, lam({ map: jt, side: THREE.DoubleSide }), true, true);
      const ban = SK.canvasTex(512, 128, (c, W, h) => { c.fillStyle = '#c8322b'; c.fillRect(0, 0, W, h); c.fillStyle = '#fff3dc'; c.font = '84px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText('점프!', W / 2, h / 2 + 4); });
      for (const sd of [-1, 1]) { place(add(new THREE.PlaneGeometry(6, 1.5), bas({ map: ban, side: THREE.DoubleSide })), j.s - 26, sd * (w + 1.2), 3.2, Math.PI); }
    }
    /* 단풍나무 세 가지 색, 소나무 */
    const tree = cs => SK.merge([SK.part(new THREE.CylinderGeometry(.22, .4, 3.4, 6), 0x6a4630, 0, 1.6), SK.part(ico(2), cs[0], 0, 4.6, 0, 0, 0, 0, 1, .85, 1), SK.part(ico(1.5), cs[1], 1.5, 3.8, .5), SK.part(ico(1.45), cs[2], -1.3, 3.9, -.6), SK.part(ico(1.2), cs[1], .1, 5.9, -.3)]);
    const pine = SK.merge([SK.part(new THREE.CylinderGeometry(.25, .42, 3, 6), 0x5d3f2c, 0, 1.4), ...[0, 1, 2].map(i => SK.part(new THREE.ConeGeometry(2.5 - i * .6, 2.7, 8), [0x2f6b4f, 0x387a58, 0x438a62][i], 0, 3.4 + i * 1.6))]);
    const near = spots(330, w + 9, w + 46, .85, 1.5, 5.5), deep = onLand(spots(520, w + 46, 240, 1.3, 2.7, 8)), kinds = [[], [], [], []]; onLand(near).forEach(p => kinds[R() < .2 ? 3 : R() * 3 | 0].push(p));
    const puff = SK.merge([SK.part(new THREE.CylinderGeometry(.25, .4, 3, 4, 1, true), 0x6a4630, 0, 1.3), SK.part(ico(2.5, 0), 0xffffff, 0, 4.3), SK.part(ico(1.6, 0), 0xf2e6dc, 1.3, 5, .6)]), dm = scatter(puff, flat(), deep, false); deep.forEach((_, i) => dm.setColorAt(i, c.set([0xd93a24, 0xf0862a, 0xf2b632, 0xc42d22, 0x4b8a58][R() * 5 | 0]))); // 먼 나무는 가볍게
    [tree([0xd93a24, 0xe8542c, 0xc42d22]), tree([0xf0862a, 0xf59d33, 0xe06f1f]), tree([0xf2b632, 0xf7c84a, 0xe09e24]), pine].forEach((q, i) => scatter(q, flat(), kinds[i], true));
    /* 억새와 돌탑 */
    const reed = SK.merge([0, 1, 2, 3, 4].map(i => SK.part(new THREE.ConeGeometry(.13, 1.7, 4), i & 1 ? 0xf3e2bb : 0xe2c68f, Math.cos(i * 1.3) * .35, .8, Math.sin(i * 1.3) * .35, Math.sin(i) * .25, 0, Math.cos(i) * .25))); scatter(reed, vc, onLand(spots(260, w + 6, w + 22, .8, 1.5, 2.5)), false);
    const cairn = SK.merge([0, 1, 2, 3, 4].map(i => SK.part(new THREE.IcosahedronGeometry(1.15 - i * .2, 0), i & 1 ? 0xa59a94 : 0x8d837e, (i % 2) * .1, .5 + i * .85, 0, i, i * 2, 0, 1, .6, 1))); scatter(cairn, flat(), onLand(spots(16, w + 8, w + 15, .9, 1.4, 40)));
    /* 정자와 한옥 */
    const roof = (rx, rz, h, y, o) => { const q = new THREE.ConeGeometry(1, h, 4, 1); q.rotateY(Math.PI / 4); o.push(SK.part(q, 0x3f4453, 0, y + h / 2, 0, 0, 0, 0, rx * 1.42, 1, rz * 1.42), SK.part(new THREE.BoxGeometry(rx * 2, .28, rz * 2), 0x2f5d50, 0, y - .1)); for (const [a, b] of [[1, 1], [-1, 1], [1, -1], [-1, -1]]) o.push(SK.part(new THREE.ConeGeometry(.28, 1.5, 4), 0x3f4453, a * rx * .98, y + .35, b * rz * .98, b * .9, 0, -a * .9)); };
    const pav = [SK.part(new THREE.CylinderGeometry(4.6, 5, 1, 8), 0xbdb2a8, 0, .3)]; for (let i = 0; i < 6; i++) { const a = i * 1.047; pav.push(SK.part(new THREE.CylinderGeometry(.22, .22, 3.8, 8), 0xb5322a, Math.cos(a) * 3.3, 2.7, Math.sin(a) * 3.3)); } pav.push(SK.part(new THREE.CylinderGeometry(3.7, 3.7, .35, 6), 0x2f7d68, 0, 4.5)); const pr = new THREE.ConeGeometry(5.6, 2.6, 6); pav.push(SK.part(pr, 0x3f4453, 0, 6), SK.part(new THREE.SphereGeometry(.4, 8, 6), 0xf2b632, 0, 7.5));
    scatter(SK.merge(pav), flat(), onLand(spots(7, w + 14, w + 30, 1.1, 1.5, 120)).map(p => Object.assign(p, { y: p.y + .6 })));
    const hs2 = [SK.part(new THREE.BoxGeometry(10, 1, 6), 0xb7aaa0, 0, .2), SK.part(new THREE.BoxGeometry(9, 3, 5), 0xf6ead2, 0, 2.1)]; for (let i = 0; i < 5; i++) hs2.push(SK.part(new THREE.BoxGeometry(.3, 3, 5.2), 0x7a4a2c, -4.5 + i * 2.25, 2.1)); for (let i = 0; i < 4; i++) hs2.push(SK.part(new THREE.BoxGeometry(1.4, 1.9, 5.1), 0xfff2c4, -3.4 + i * 2.25, 1.8)); roof(6.2, 4.3, 2.6, 3.9, hs2);
    scatter(SK.merge(hs2), flat(), onLand(spots(16, w + 15, w + 50, 1, 1.4, 34)).map(p => Object.assign(p, { y: p.y + .7 })));
    /* 길 위를 가로지르는 붉은 문과 등불 */
    const gt = []; for (const s of [-1, 1]) gt.push(SK.part(new THREE.CylinderGeometry(.5, .6, 12, 10), 0xc8322b, s * (w + 1.2), 5)); for (const y of [8.4, 9.9]) gt.push(SK.part(new THREE.CylinderGeometry(.19, .19, w * 2 + 2.4, 8), 0xc8322b, 0, y, 0, 0, 0, Math.PI / 2)); for (let i = -10; i <= 10; i++) { const tall = i ? 0 : 1.1; gt.push(SK.part(new THREE.CylinderGeometry(.08, .08, 4.1 + tall, 5), 0xd9473c, i * 1.5, 9.9 + tall / 2), SK.part(new THREE.ConeGeometry(.2, .75, 6), 0xd9473c, i * 1.5, 12.3 + tall)); }
    for (const s of [-1, 1]) gt.push(SK.part(new THREE.CylinderGeometry(1.15, 1.15, .3, 20, 1, false, 0, Math.PI), s > 0 ? 0xd8342a : 0x2c5fc4, 0, 9.15, 0, Math.PI / 2, s > 0 ? Math.PI / 2 : -Math.PI / 2, 0)); const gg = SK.merge(gt);
    const ok = s => !track.jumps.some(j => { const a = track.wrap(s - j.s + 20); return a < 110; }); for (const f of [.13, .26, .40, .60, .72, .88]) if (ok(f * track.L)) place(add(gg, vc, true), f * track.L, 0, 0);
    const lan = [], lp = along(21, w + .2), lg2 = SK.merge([SK.part(new THREE.CylinderGeometry(.07, .07, 3.2, 5), 0x5a3a26, 0, 1.6), SK.part(new THREE.BoxGeometry(.9, .07, .07), 0x5a3a26, .4, 3.1)]), lt = SK.merge([SK.part(new THREE.CylinderGeometry(.3, .3, .42, 10), 0xe5392e, .75, 2.72), SK.part(new THREE.CylinderGeometry(.3, .3, .42, 10), 0x2c66c9, .75, 2.3), SK.part(new THREE.CylinderGeometry(.12, .12, .1, 8), 0xffe08a, .75, 2.05)]); lp.forEach(p => p.r += Math.PI); scatter(lg2, vc, lp, false); scatter(lt, vcb, lp, false);
    /* 먼 산, 구름, 흩날리는 단풍잎 */
    const mt = []; for (let i = 0; i < 20; i++) { const a = i / 20 * 6.28 + R() * .2, d = 640 + R() * 120, h = 75 + R() * 85; mt.push(SK.part(new THREE.ConeGeometry(h * 1.25, h, 7), [0x9c86a0, 0x8d7c9c, 0xb0929c][i % 3], cx + Math.cos(a) * d, h / 2 - 12, cz + Math.sin(a) * d, 0, R() * 3)); } add(SK.merge(mt), flat());
    const cl = cloudPuff(0xffffff), cs = []; for (let i = 0; i < 20; i++) { const a = R() * 6.28, d = 240 + R() * 430; cs.push({ x: cx + Math.cos(a) * d, y: 150 + R() * 80, z: cz + Math.sin(a) * d, r: R() * 6, s: 1 + R() * 1.5 }); } scatter(cl, new THREE.MeshLambertMaterial({ color: 0xfff4ea, emissive: 0xcf9f86, fog: false }), cs, false);
    const lf = new THREE.PlaneGeometry(.34, .34), ln = 130, lim = new THREE.InstancedMesh(lf, bas({ side: THREE.DoubleSide }), ln), lo = new THREE.Object3D(), ls = []; for (let i = 0; i < ln; i++) { ls.push([R() * 44, R() * 13, R() * 44, R() * 6, .8 + R()]); lim.setColorAt(i, c.set([0xe8452c, 0xf59d33, 0xf7c84a][i % 3])); } lim.frustumCulled = false; g.add(lim); let lt2 = 0;
    const md = (a, b) => ((a % b) + b) % b; anim.push((dt, cam) => { lt2 += dt; ls.forEach((l, i) => { const p = cam.position; lo.position.set(p.x - 22 + md(l[0] + lt2 * 1.3 - p.x, 44), p.y - 5 + md(l[1] - lt2 * l[4] * 1.3 - p.y, 13), p.z - 22 + md(l[2] + lt2 * .7 - p.z, 44)); lo.rotation.set(l[3] + lt2 * 2, l[3] * 2 + lt2, lt2 * l[4]); lo.updateMatrix(); lim.setMatrixAt(i, lo.matrix); }); lim.instanceMatrix.needsUpdate = true; });
  }

  /* ===== 설원 빙하 서킷 ===== */
  function buildGlacier() {
    const w = track.wall, flatG = o => lam(Object.assign({ vertexColors: true, flatShading: true }, o));
    /* 눈 덮인 땅: 길 옆은 길 높이에 맞추고 멀어질수록 눈 언덕 */
    const noise = (x, z) => Math.sin(x * .022 + 1.1) * Math.cos(z * .019 - .5) + .5 * Math.sin(x * .05 + z * .04);
    const Hg = (x, z) => { let wy = 0, ws = 0, bd = 1e9; for (let i = 0; i < N; i += 3) { const a = x - track.px[i], b = z - track.pz[i], d = a * a + b * b, q = 1 / Math.pow(d + 30, 3); wy += track.y[i] * q; ws += q; if (d < bd) bd = d; } const d = Math.sqrt(bd), u = Math.max(0, d - w - 20), n = noise(x, z); return wy / ws - 1.4 + Math.min(u, 60) * n * .2 + Math.pow(U.clamp(u - 60, 0, 180) / 100, 1.3) * (18 + 12 * n); };
    const Sg = 13, gx0 = box.x0 - 420, gz0 = box.z0 - 420, gnx = Math.ceil((box.x1 - box.x0 + 840) / Sg), gnz = Math.ceil((box.z1 - box.z0 + 840) / Sg), ghs = new Float32Array((gnx + 1) * (gnz + 1));
    for (let j = 0; j <= gnz; j++) for (let i = 0; i <= gnx; i++) ghs[j * (gnx + 1) + i] = Hg(gx0 + i * Sg, gz0 + j * Sg);
    { const pos = [], col = [], c = new THREE.Color(), pal = [0xf4faff, 0xe6f4ff, 0xffffff, 0xd9ecfb].map(q => new THREE.Color(q)), farC = [0xcfe6f8, 0xbfdcf2, 0xdceffc].map(q => new THREE.Color(q)); const vt = (i, j) => [gx0 + i * Sg, ghs[j * (gnx + 1) + i], gz0 + j * Sg];
      for (let j = 0; j < gnz; j++) for (let i = 0; i < gnx; i++) for (const tri of [[[i, j], [i, j + 1], [i + 1, j]], [[i + 1, j], [i, j + 1], [i + 1, j + 1]]]) { const v = tri.map(q => vt(...q)), hi = Math.max(v[0][1], v[1][1], v[2][1]), lo = Math.min(v[0][1], v[1][1], v[2][1]); c.copy((hi > 16 ? farC : pal)[R() * 3 | 0]); if (hi - lo > 9) c.lerp(new THREE.Color(0x9fb8cc), .45); c.multiplyScalar(.95 + R() * .1); for (const q of v) { pos.push(...q); col.push(c.r, c.g, c.b); } }
      const tg = new THREE.BufferGeometry(); tg.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); tg.setAttribute('color', new THREE.Float32BufferAttribute(col, 3)); tg.computeVertexNormals(); add(tg, flatG(), false, true); }
    const land = (x, z) => { const fx = (x - gx0) / Sg, fz = (z - gz0) / Sg, i = Math.max(0, Math.min(gnx - 1, Math.floor(fx))), j = Math.max(0, Math.min(gnz - 1, Math.floor(fz))), u = fx - i, v = fz - j, q = (a, b) => ghs[b * (gnx + 1) + a]; return u + v < 1 ? q(i, j) + (q(i + 1, j) - q(i, j)) * u + (q(i, j + 1) - q(i, j)) * v : q(i + 1, j + 1) + (q(i, j + 1) - q(i + 1, j + 1)) * (1 - u) + (q(i + 1, j) - q(i + 1, j + 1)) * (1 - v); };
    g.userData.landAt = land; const onL = a => a.map(p => (p.y = land(p.x, p.z) - .15, p));
    /* 길가 눈둑과 눈벽 */
    for (const s of [-1, 1]) {
      add(ribbon(s * (half + 1.3), .04, s * w, .04, 10), lam({ color: 0xffffff, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * w, 0, s * (w + 1.8), 1.2, 10, i => (i % 4 < 2 ? 0xdcefff : 0xffffff)), lam({ vertexColors: true, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * (w + 1.8), 1.2, s * (w + 8), -1.5, 10), lam({ color: 0xf2faff, side: THREE.DoubleSide }), false, true);
    }
    /* 얼음 동굴 아치 터널 2곳 */
    const iceMat = new THREE.MeshLambertMaterial({ color: 0x8fdcff, emissive: 0x2a7fae, transparent: true, opacity: .6, side: THREE.DoubleSide, depthWrite: false });
    for (const [f0, f1] of [[.205, .30], [.665, .76]]) {
      const n = 8;
      for (let i = 0; i < n; i++) {
        const s = (f0 + (f1 - f0) * i / (n - 1)) * track.L;
        const m = add(new THREE.TorusGeometry(half + 1.5, .95, 6, 22, Math.PI), iceMat, false, false); place(m, s, 0, .2);
        /* 고드름 */
        for (const lat of [-half * .55, 0, half * .55]) { const p = track.at(s, lat); const ic = add(new THREE.ConeGeometry(.32, 2.6, 6), iceMat, false, false); ic.position.set(p.x, p.y + 6.2, p.z); }
      }
      for (const s of [-1, 1]) add(ribbon(s * (half + 1.9), .1, s * (half + 2.8), .9, 10), lam({ color: 0xbfe8ff, transparent: true, opacity: .75, side: THREE.DoubleSide }), false, false);
    }
    /* 점프대 */
    for (const j of track.jumps) buildJumpRamp(j, '#3fa9f5', '#ffffff', '점프!', '#2f7bff');
    /* 소나무(눈 덮인) */
    const pine = SK.merge([SK.part(new THREE.CylinderGeometry(.25, .4, 3, 6), 0x5b4636, 0, 1.4), ...[0, 1, 2].map(i => SK.part(new THREE.ConeGeometry(2.5 - i * .55, 2.8, 8), [0x256b52, 0x2e7f62, 0x3b9070][i], 0, 3.5 + i * 1.6)), ...[0, 1, 2].map(i => SK.part(new THREE.ConeGeometry(1.6 - i * .4, 1.1, 8), 0xffffff, 0, 4.2 + i * 1.6))]);
    scatter(pine, lam({ vertexColors: true, flatShading: true }), onL(spots(230, w + 8, w + 70, .85, 1.7, 5)));
    /* 얼음 결정 */
    const cry = SK.merge([SK.part(new THREE.OctahedronGeometry(1.7, 0), 0x9fe6ff, 0, 2.2, 0, 0, 0, .2, .7, 1.9, .7), SK.part(new THREE.OctahedronGeometry(1.0, 0), 0xcff4ff, 1.4, 1.2, .4, .3, 0, -.4, .7, 1.6, .7), SK.part(new THREE.OctahedronGeometry(.8, 0), 0x7fd4ff, -1.2, 1, -.5, -.3, 0, .4, .7, 1.4, .7)]);
    scatter(cry, new THREE.MeshLambertMaterial({ vertexColors: true, emissive: 0x2a6f9f }), onL(spots(70, w + 6, w + 40, .7, 1.6, 6)));
    /* 이글루 */
    const ig = SK.merge([SK.part(new THREE.SphereGeometry(3, 14, 9, 0, 6.3, 0, 1.57), 0xf4fbff, 0, 0, 0), SK.part(new THREE.CylinderGeometry(.85, .85, 1.4, 10, 1, false, 0, Math.PI), 0x9ec6e0, 1.6, .7, 0, 0, 0, Math.PI / 2)]); scatter(ig, lam({ vertexColors: true }), onL(spots(12, w + 10, w + 28, 1, 1.5, 55)));
    /* 눈사람 */
    const sman = SK.merge([SK.part(new THREE.SphereGeometry(1.1, 12, 9), 0xffffff, 0, 1, 0), SK.part(new THREE.SphereGeometry(.78, 12, 9), 0xffffff, 0, 2.5, 0), SK.part(new THREE.SphereGeometry(.55, 12, 9), 0xffffff, 0, 3.6, 0), SK.part(new THREE.ConeGeometry(.13, .5, 6), 0xff8a1f, 0, 3.55, .6, Math.PI / 2), SK.part(new THREE.SphereGeometry(.08, 6, 5), 0x222222, -.18, 3.75, .48), SK.part(new THREE.SphereGeometry(.08, 6, 5), 0x222222, .18, 3.75, .48), SK.part(new THREE.CylinderGeometry(.42, .42, .12, 12), 0x2f7bff, 0, 4.05, 0), SK.part(new THREE.CylinderGeometry(.42, .42, .12, 12), 0x2f7bff, 0, 4.35, 0)]);
    scatter(sman, lam({ vertexColors: true }), onL(spots(14, w + 5, w + 18, 1, 1.4, 30)));
    /* 빙하 벽 (푸른 얼음 덩어리) */
    const wallIce = SK.merge([SK.part(new THREE.BoxGeometry(12, 14, 5), 0x7fc9ee, 0, 6, 0, 0, 0, .06), SK.part(new THREE.BoxGeometry(7, 19, 4), 0x9fdcff, 4, 8, .8, 0, 0, -.08), SK.part(new THREE.BoxGeometry(5, 9, 6), 0xc9f0ff, -5, 4, -.5)]);
    scatter(wallIce, new THREE.MeshLambertMaterial({ vertexColors: true, transparent: true, opacity: .82 }), onL(spots(26, w + 30, w + 110, 1.1, 2.2, 30)));
    /* 눈 덮인 지름길(장식) */
    sideTrail(.46, .52, 16, 5.5, 0xe6f6ff, .04);
    /* 먼 설산과 구름 */
    const mt = []; for (let i = 0; i < 22; i++) { const a = i / 22 * 6.28 + R() * .2, d = 640 + R() * 140, h = 80 + R() * 95; mt.push(SK.part(new THREE.ConeGeometry(h * 1.2, h, 7), [0xdfefff, 0xb9d8f2, 0xcfe6fa][i % 3], cx + Math.cos(a) * d, h / 2 - 14, cz + Math.sin(a) * d, 0, R() * 3)); } add(SK.merge(mt), lam({ vertexColors: true, flatShading: true }));
    const cl = cloudPuff(0xffffff), cs = []; for (let i = 0; i < 20; i++) { const a = R() * 6.28, d = 240 + R() * 430; cs.push({ x: cx + Math.cos(a) * d, y: 140 + R() * 80, z: cz + Math.sin(a) * d, r: R() * 6, s: 1 + R() * 1.5 }); } scatter(cl, new THREE.MeshLambertMaterial({ color: 0xffffff, emissive: 0xbfdcf0, fog: false }), cs, false);
    /* 눈보라 */
    const fl = new THREE.PlaneGeometry(.3, .3), fn = 150, fim = new THREE.InstancedMesh(fl, bas({ color: 0xffffff, side: THREE.DoubleSide, transparent: true, opacity: .85 }), fn), fo = new THREE.Object3D(), fs = [];
    for (let i = 0; i < fn; i++) fs.push([R() * 44, R() * 14, R() * 44, R() * 6, 1 + R() * 2]); fim.frustumCulled = false; g.add(fim); let ft = 0; const md = (a, b) => ((a % b) + b) % b;
    anim.push((dt, cam) => { ft += dt; const p = cam.position; fs.forEach((l, i) => { fo.position.set(p.x - 22 + md(l[0] + ft * 2.4 * l[4] - p.x, 44), p.y - 4 + md(l[1] - ft * 1.6 * l[4] - p.y, 14), p.z - 22 + md(l[2] + ft * 1.1 - p.z, 44)); fo.rotation.set(ft * l[3], ft * l[5], ft); fo.scale.setScalar(l[4] * .9); fo.updateMatrix(); fim.setMatrixAt(i, fo.matrix); }); fim.instanceMatrix.needsUpdate = true; });
  }

  /* ===== 사막 오아시스 서킷 ===== */
  function buildDesert() {
    const w = track.wall, flat = o => lam(Object.assign({ vertexColors: true, flatShading: true }, o));
    const sandTex = SK.canvasTex(256, 256, (c, W, H) => { c.fillStyle = '#e8c07a'; c.fillRect(0, 0, W, H); for (let i = 0; i < 260; i++) { c.strokeStyle = `rgba(${R() > .5 ? '255,238,196' : '190,140,80'},${.10 + R() * .14})`; c.lineWidth = 2 + R() * 4; const y = R() * H; c.beginPath(); c.moveTo(0, y); c.bezierCurveTo(W * .3, y - 12, W * .6, y + 12, W, y); c.stroke(); } }, true);
    sandTex.repeat.set(60, 60); const gg = new THREE.PlaneGeometry(1800, 1800); gg.rotateX(-Math.PI / 2);
    add(gg, lam({ map: sandTex }), false, true).position.set(cx, -.16, cz);
    /* 모래 언덕 땅: 도로 높낮이에 맞춘 큰 언덕 */
    const Hd = (x, z) => { let wy = 0, ws = 0, bd = 1e9; for (let i = 0; i < N; i += 6) { const a = x - track.px[i], b = z - track.pz[i], d = a * a + b * b, q = 1 / Math.pow(d + 60, 2.4); wy += track.y[i] * q; ws += q; if (d < bd) bd = d; } const dd = Math.sqrt(bd); return Math.max(-2.4, wy / ws - 2.2 + Math.max(0, dd - w - 12) * .05 * Math.sin(x * .02 + z * .017)); };
    const S2 = 24, x0 = box.x0 - 360, z0 = box.z0 - 360, n2x = Math.ceil((box.x1 - box.x0 + 720) / S2), n2z = Math.ceil((box.z1 - box.z0 + 720) / S2), hs2 = new Float32Array((n2x + 1) * (n2z + 1));
    for (let j = 0; j <= n2z; j++) for (let i = 0; i <= n2x; i++) hs2[j * (n2x + 1) + i] = Hd(x0 + i * S2, z0 + j * S2);
    { const pos = [], col = [], c = new THREE.Color(), pal = [0xe9c684, 0xdfb46c, 0xf0d49a, 0xd6a65c].map(q => new THREE.Color(q)); const vt = (i, j) => [x0 + i * S2, hs2[j * (n2x + 1) + i], z0 + j * S2];
      for (let j = 0; j < n2z; j++) for (let i = 0; i < n2x; i++) for (const tri of [[[i, j], [i, j + 1], [i + 1, j]], [[i + 1, j], [i, j + 1], [i + 1, j + 1]]]) { const v = tri.map(q => vt(...q)); c.copy(pal[R() * 4 | 0]).multiplyScalar(.94 + R() * .12); for (const q of v) { pos.push(...q); col.push(c.r, c.g, c.b); } }
      const tg = new THREE.BufferGeometry(); tg.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); tg.setAttribute('color', new THREE.Float32BufferAttribute(col, 3)); tg.computeVertexNormals(); add(tg, flat(), false, true); }
    const land = (x, z) => { const fx = (x - x0) / S2, fz = (z - z0) / S2, i = Math.max(0, Math.min(n2x - 1, Math.floor(fx))), j = Math.max(0, Math.min(n2z - 1, Math.floor(fz))), u = fx - i, v = fz - j, q = (a, b) => hs2[b * (n2x + 1) + a]; return u + v < 1 ? q(i, j) + (q(i + 1, j) - q(i, j)) * u + (q(i, j + 1) - q(i, j)) * v : q(i + 1, j + 1) + (q(i, j + 1) - q(i + 1, j + 1)) * (1 - u) + (q(i + 1, j) - q(i + 1, j + 1)) * (1 - v); };
    g.userData.landAt = land; const onL = a => a.map(p => (p.y = land(p.x, p.z) - .1, p));
    /* 길가 모래 둑 */
    for (const s of [-1, 1]) {
      add(ribbon(s * (half + 1.3), .04, s * w, .04, 10), lam({ color: 0xdcae66, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * w, 0, s * (w + 2.2), 1.3, 10, i => (i % 3 < 2 ? 0xe6c084 : 0xd7aa60)), lam({ vertexColors: true, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * (w + 2.2), 1.3, s * (w + 9), -1.2, 10), lam({ color: 0xddb26a, side: THREE.DoubleSide }), false, true);
    }
    /* 점프대 */
    for (const j of track.jumps) buildJumpRamp(j, '#f4b62c', '#7a3f1c', '점프!', '#c9641f');
    /* 오아시스로 빠지는 모래 지름길(장식) */
    sideTrail(.40, .50, 15, 5, 0xefd093, .04);
    /* 사막 유적 아치 (모래색 기둥 + 상인방) */
    const gate = SK.merge([
      SK.part(new THREE.BoxGeometry(1.6, 11, 1.6), 0xd8b382, half + 1.8, 5.5, 0), SK.part(new THREE.BoxGeometry(1.6, 11, 1.6), 0xd8b382, -half - 1.8, 5.5, 0),
      SK.part(new THREE.BoxGeometry(half * 2 + 6.5, 1.5, 1.9), 0xc9a06c, 0, 11.2, 0), SK.part(new THREE.BoxGeometry(half * 2 + 3.2, 1.0, 1.5), 0xe2c18f, 0, 8.9, 0),
      SK.part(new THREE.ConeGeometry(1.2, 2.4, 4), 0xc9a06c, half + 1.8, 12.8, 0, 0, .78), SK.part(new THREE.ConeGeometry(1.2, 2.4, 4), 0xc9a06c, -half - 1.8, 12.8, 0, 0, .78),
      SK.part(new THREE.BoxGeometry(2.4, .9, 2.2), 0xbf9762, half + 1.8, 10.9, 0), SK.part(new THREE.BoxGeometry(2.4, .9, 2.2), 0xbf9762, -half - 1.8, 10.9, 0)]);
    for (const f of [.11, .41, .78]) if (!track.jumps.some(j => { const a = track.wrap(f * track.L - j.s + 20); return a < 110; })) place(add(gate, flat(), true), f * track.L, 0, 0);
    /* 오아시스 연못 + 야자수 */
    const op = track.at(.47 * track.L, half + 34), oy = land(op.x, op.z);
    const pond = add(new THREE.CircleGeometry(19, 28).rotateX(-Math.PI / 2), new THREE.MeshLambertMaterial({ color: 0x2ec4e6, emissive: 0x0d5f7a, emissiveIntensity: .5 }), false, false); pond.position.set(op.x, oy + .45, op.z); pond.scale.set(1.25, 1, .85);
    const pondRim = add(new THREE.RingGeometry(19, 22.5, 28).rotateX(-Math.PI / 2), lam({ color: 0x8ed46b }), false, true); pondRim.position.set(op.x, oy + .5, op.z); pondRim.scale.set(1.25, 1, .85);
    const leaf = new THREE.SphereGeometry(1, 6, 4), pp = [];
    for (let i = 0; i < 5; i++) pp.push(SK.part(new THREE.CylinderGeometry(.3 - i * .025, .36 - i * .025, 1.7, 7), i & 1 ? 0xb07a44 : 0xc08c52, i * i * .07, .8 + i * 1.6, 0, 0, 0, -.05 * i));
    for (let i = 0; i < 7; i++) { const a = i / 7 * 6.28; pp.push(SK.part(leaf, i & 1 ? 0x2fae5a : 0x45c767, 1.25 + Math.cos(a) * 1.9, 8 - .25, Math.sin(a) * 1.9, 0, -a, -.35, 2.3, .16, .62)); }
    pp.push(SK.part(leaf, 0x7a4a24, 1.4, 7.7, .4, 0, 0, 0, .35), SK.part(leaf, 0x7a4a24, 1.1, 7.6, -.35, 0, 0, 0, .35));
    const palm = SK.merge(pp), palms = [];
    for (let i = 0; i < 14; i++) { const a = i / 14 * 6.28 + .3, d = 22 + (i % 3) * 2.5, px = op.x + Math.cos(a) * d * 1.2, pz = op.z + Math.sin(a) * d * .8; palms.push({ x: px, z: pz, y: land(px, pz) - .1, r: R() * 6.28, s: .95 + R() * .4 }); }
    palms.push(...onL(spots(50, w + 14, w + 90, .9, 1.5, 18).filter(p => Math.hypot(p.x - op.x, p.z - op.z) > 26)));
    scatter(palm, vc, palms);
    /* 선인장 */
    const cactus = SK.merge([SK.part(new THREE.CapsuleGeometry(.55, 3.2, 3, 8), 0x2f9a55, 0, 2.2, 0), SK.part(new THREE.CapsuleGeometry(.35, 1.2, 3, 6), 0x38aa60, 1.1, 2.6, 0, 0, 0, -.5), SK.part(new THREE.CapsuleGeometry(.35, 1.1, 3, 6), 0x38aa60, -1.0, 2.1, 0, 0, 0, .5), SK.part(new THREE.SphereGeometry(.22, 6, 5), 0xff7ab8, 0, 4.2, 0)]);
    scatter(cactus, flat(), onL(spots(120, w + 5, w + 60, .7, 1.5, 4)));
    /* 바위와 모래 언덕 봉우리 */
    const rockG = SK.merge([SK.part(new THREE.IcosahedronGeometry(1.8, 0), 0xb48b5c, 0, .8, 0, 0, 0, 0, 1.3, .8, 1), SK.part(new THREE.IcosahedronGeometry(1.1, 0), 0xc79d6a, 1.4, .5, .4, .4, .4)]);
    scatter(rockG, flat(), onL(spots(150, w + 5, w + 80, .7, 1.9, 5)));
    /* 먼 피라미드와 모래산 */
    const pyr = []; for (const [px, pz, s] of [[cx - 320, cz + 260, 1.2], [cx + 420, cz - 200, 1.5], [cx - 260, cz - 320, .9]]) { pyr.push(SK.part(new THREE.ConeGeometry(62, 84, 4), 0xdcb878, px, 42, pz, 0, .78, 0, s, s, s)); pyr.push(SK.part(new THREE.ConeGeometry(62, 84, 4), 0xefd399, px, 42, pz, 0, .78, 0, s * 1.01, s * .38, s * 1.01)); }
    add(SK.merge(pyr), flat(), false);
    const mt = []; for (let i = 0; i < 18; i++) { const a = i / 18 * 6.28 + R() * .25, d = 680 + R() * 110, h = 50 + R() * 70; mt.push(SK.part(new THREE.ConeGeometry(h * 1.6, h, 7), [0xdaa964, 0xc99655, 0xe2b877][i % 3], cx + Math.cos(a) * d, h / 2 - 12, cz + Math.sin(a) * d, 0, R() * 3)); } add(SK.merge(mt), flat());
    const cl = cloudPuff(0xfff3dc), cs = []; for (let i = 0; i < 14; i++) { const a = R() * 6.28, d = 260 + R() * 420; cs.push({ x: cx + Math.cos(a) * d, y: 150 + R() * 70, z: cz + Math.sin(a) * d, r: R() * 6, s: .9 + R() * 1.2 }); } scatter(cl, new THREE.MeshLambertMaterial({ color: 0xfff3dc, emissive: 0xd9a75e, fog: false }), cs, false);
    /* 날리는 모래먼지 */
    const sl = new THREE.PlaneGeometry(.5, .16), sn = 120, sim = new THREE.InstancedMesh(sl, bas({ color: 0xf2d49a, side: THREE.DoubleSide, transparent: true, opacity: .6 }), sn), so = new THREE.Object3D(), ss = [];
    for (let i = 0; i < sn; i++) ss.push([R() * 50, R() * 10, R() * 50, R() * 2, 2 + R() * 2]); sim.frustumCulled = false; g.add(sim); let st = 0; const md = (a, b) => ((a % b) + b) % b;
    anim.push((dt, cam) => { st += dt; const p = cam.position; ss.forEach((l, i) => { so.position.set(p.x - 25 + md(l[0] + st * 6 * l[4] - p.x, 50), p.y - 3 + md(l[1] + Math.sin(st * 2 + i) * .3 - p.y, 10), p.z - 25 + md(l[2] + st * 1.6 - p.z, 50)); so.rotation.set(0, st * .6 + i, .15 * Math.sin(st * 4 + i)); so.scale.set(l[4], 1, 1); so.updateMatrix(); sim.setMatrixAt(i, so.matrix); }); sim.instanceMatrix.needsUpdate = true; });
  }

  /* ===== 구름 하늘길 서킷 ===== */
  function buildSky() {
    /* 아래 구름 바다 */
    const seaTex = SK.canvasTex(256, 256, (c, W, H) => { c.fillStyle = '#dff1ff'; c.fillRect(0, 0, W, H); for (let i = 0; i < 70; i++) { c.fillStyle = `rgba(255,255,255,${.25 + R() * .35})`; c.beginPath(); c.ellipse(R() * W, R() * H, 16 + R() * 28, 10 + R() * 16, R() * 3, 0, 7); c.fill(); } }, true);
    seaTex.repeat.set(40, 40);
    const sg = new THREE.PlaneGeometry(2400, 2400); sg.rotateX(-Math.PI / 2); add(sg, lam({ map: seaTex, color: 0xffffff }), false, false).position.set(cx, -34, cz);
    anim.push(dt => { seaTex.offset.x += dt * .004; seaTex.offset.y += dt * .006; });
    /* 큰 구름 뭉치 층 (구름 바다의 입체감) */
    const puff = cloudPuff(0xffffff), cs = [];
    for (let i = 0; i < 90; i++) { const x = box.x0 - 300 + R() * (box.x1 - box.x0 + 600), z = box.z0 - 300 + R() * (box.z1 - box.z0 + 600); if (track.distTo(x, z) < half + 12) continue; cs.push({ x, y: -30 + R() * 10, z, r: R() * 6, s: 1.2 + R() * 1.8 }); }
    scatter(puff, new THREE.MeshLambertMaterial({ color: 0xffffff, emissive: 0xa9c8e8, fog: false }), cs, false);
    /* 길가 구름 둔덕 (낭떠러지) */
    for (const s of [-1, 1]) {
      add(ribbon(s * (half + 1.3), .04, s * (half + 3.2), .3, 10, i => (i & 1 ? 0xffffff : 0xf2f7ff)), lam({ vertexColors: true, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * (half + 3.2), .3, s * (half + 6.5), -2.2, 10), lam({ color: 0xf4f9ff, side: THREE.DoubleSide, transparent: true, opacity: .92 }), false, true);
    }
    /* 점프대 */
    for (const j of track.jumps) buildJumpRamp(j, '#8fd6ff', '#ffffff', '구름 점프!', '#4aa8ff');
    /* 상승기류 기둥 (부스터 패드 위) */
    const upMat = new THREE.MeshBasicMaterial({ color: 0x9fe8ff, transparent: true, opacity: .22, depthWrite: false, side: THREE.DoubleSide, blending: THREE.AdditiveBlending });
    for (const pd of track.pads) { const m = add(new THREE.CylinderGeometry(2.4, 3.4, 16, 14, 1, true), upMat, false, false); m.position.set(pd.x, pd.y + 8, pd.z); }
    /* 레인보우 아치 */
    const rb = [0xff8fb5, 0xffc46a, 0xfff08a, 0x9fe8a8, 0x8fd0ff, 0xb9a4ff];
    for (const f of [.18, .50, .82]) { for (let i = 0; i < rb.length; i++) { const m = add(new THREE.TorusGeometry(half + 1.8 + i * .42, .21, 5, 24, Math.PI), bas({ color: rb[i], transparent: true, opacity: .8 }), false, false); place(m, f * track.L, 0, .3); } }
    /* 떠 있는 섬과 구름 소품 */
    const isle = SK.merge([SK.part(new THREE.ConeGeometry(6, 9, 7), 0x8a7f78, 0, -4.5, 0, Math.PI), SK.part(new THREE.CylinderGeometry(6, 5.2, 1.4, 8), 0x6ecf6a, 0, .2, 0), SK.part(new THREE.ConeGeometry(3.2, 6, 7), 0xa59a92, 2, -9, 1, Math.PI)]);
    const isles = []; for (let i = 0; i < 26; i++) { const a = R() * 6.28, d = half + 16 + R() * 90; const p = track.at(R() * track.L, 0); isles.push({ x: p.x + Math.cos(a) * d, y: 2 + R() * 26, z: p.z + Math.sin(a) * d, r: R() * 6, s: .7 + R() * 1.3 }); }
    const islM = scatter(isle, lam({ vertexColors: true, flatShading: true }), isles); let islT = 0; const baseY = isles.map(p => p.y);
    anim.push(dt => { islT += dt; const o = new THREE.Object3D(); isles.forEach((p, i) => { o.position.set(p.x, baseY[i] + Math.sin(islT * .7 + i) * .8, p.z); o.rotation.set(0, p.r, 0); o.scale.setScalar(p.s); o.updateMatrix(); islM.setMatrixAt(i, o.matrix); }); islM.instanceMatrix.needsUpdate = true; });
    /* 둥실 떠 있는 구름 뭉치들 */
    const cs2 = []; for (let i = 0; i < 40; i++) { const p = track.at(R() * track.L, (R() > .5 ? 1 : -1) * (half + 10 + R() * 55)); cs2.push({ x: p.x, y: 6 + R() * 30, z: p.z, r: R() * 6, s: .6 + R() * 1.1 }); }
    scatter(puff, new THREE.MeshLambertMaterial({ color: 0xffffff, emissive: 0xb9d6f2, fog: false }), cs2, false);
    /* 반짝이 */
    const spr = []; for (let i = 0; i < 220; i++) { const p = track.at(R() * track.L, (R() * 2 - 1) * (half + 18)); spr.push(p.x, p.y + 3 + R() * 24, p.z); }
    const sG = new THREE.BufferGeometry(); sG.setAttribute('position', new THREE.Float32BufferAttribute(spr, 3));
    const st = new THREE.Points(sG, new THREE.ShaderMaterial({ transparent: true, depthWrite: false, vertexShader: 'void main(){gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);gl_PointSize=4.;}', fragmentShader: 'void main(){gl_FragColor=vec4(1.,1.,.92,.85);}' })); st.frustumCulled = false; g.add(st);
  }

  /* ===== 용암 화산 서킷 ===== */
  function buildVolcano() {
    const w = track.wall, flat = o => lam(Object.assign({ vertexColors: true, flatShading: true }, o));
    /* 용암 바다 (아래) */
    const seaTex = SK.canvasTex(256, 256, (c, W, H) => { c.fillStyle = '#ff4a10'; c.fillRect(0, 0, W, H); for (let i = 0; i < 90; i++) { c.fillStyle = `rgba(${R() > .5 ? '255,214,110' : '68,16,10'},${.25 + R() * .4})`; c.beginPath(); c.ellipse(R() * W, R() * H, 8 + R() * 30, 4 + R() * 12, R() * 3, 0, 7); c.fill(); } }, true);
    seaTex.repeat.set(60, 60);
    const sg = new THREE.PlaneGeometry(2600, 2600); sg.rotateX(-Math.PI / 2); const sea = add(sg, bas({ map: seaTex }), false, false); sea.position.set(cx, -14, cz);
    anim.push(dt => { seaTex.offset.x += dt * .01; seaTex.offset.y += dt * .016; });
    /* 검은 암석 땅 (길 높이에 맞춘 지형) */
    const Hv = (x, z) => { let wy = 0, ws = 0, bd = 1e9; for (let i = 0; i < N; i += 5) { const a = x - track.px[i], b = z - track.pz[i], d = a * a + b * b, q = 1 / Math.pow(d + 80, 2.6); wy += track.y[i] * q; ws += q; if (d < bd) bd = d; } const dd = Math.sqrt(bd), u = Math.max(0, dd - w - 10); return wy / ws - 2.2 + Math.min(u, 40) * .16 * Math.sin(x * .03 + 1.1) * Math.cos(z * .025) + Math.pow(Math.max(0, u - 40), 1.2) * .35 * (.5 + .5 * Math.sin(x * .01 + z * .013)); };
    const S = 16, x0 = box.x0 - 380, z0 = box.z0 - 380, nx = Math.ceil((box.x1 - box.x0 + 760) / S), nz = Math.ceil((box.z1 - box.z0 + 760) / S), hs = new Float32Array((nx + 1) * (nz + 1));
    for (let j = 0; j <= nz; j++) for (let i = 0; i <= nx; i++) hs[j * (nx + 1) + i] = Hv(x0 + i * S, z0 + j * S);
    { const pos = [], col = [], c = new THREE.Color(), pal = [0x3a3238, 0x2e272c, 0x453a3e, 0x33262a].map(q => new THREE.Color(q)); const vt = (i, j) => [x0 + i * S, hs[j * (nx + 1) + i], z0 + j * S];
      for (let j = 0; j < nz; j++) for (let i = 0; i < nx; i++) for (const tri of [[[i, j], [i, j + 1], [i + 1, j]], [[i + 1, j], [i, j + 1], [i + 1, j + 1]]]) { const v = tri.map(q => vt(...q)); const hi = Math.max(v[0][1], v[1][1], v[2][1]); c.copy(pal[R() * 4 | 0]); if (hi > 60 && R() > .82) c.set(0xff7a2a); c.multiplyScalar(.9 + R() * .2); for (const q of v) { pos.push(...q); col.push(c.r, c.g, c.b); } }
      const tg = new THREE.BufferGeometry(); tg.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); tg.setAttribute('color', new THREE.Float32BufferAttribute(col, 3)); tg.computeVertexNormals(); add(tg, flat(), false, true); }
    const land = (x, z) => { const fx = (x - x0) / S, fz = (z - z0) / S, i = Math.max(0, Math.min(nx - 1, Math.floor(fx))), j = Math.max(0, Math.min(nz - 1, Math.floor(fz))), u = fx - i, v = fz - j, q = (a, b) => hs[b * (nx + 1) + a]; return u + v < 1 ? q(i, j) + (q(i + 1, j) - q(i, j)) * u + (q(i, j + 1) - q(i, j)) * v : q(i + 1, j + 1) + (q(i, j + 1) - q(i + 1, j + 1)) * (1 - u) + (q(i + 1, j) - q(i + 1, j + 1)) * (1 - v); };
    g.userData.landAt = land; const onL = a => a.map(p => (p.y = land(p.x, p.z) - .15, p));
    /* 길가 바위 벽과 발광 띠 */
    for (const s of [-1, 1]) {
      add(ribbon(s * (half + 1.3), .04, s * w, .04, 10), lam({ color: 0x2c2429, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * w, 0, s * w, 1.5, 10), lam({ color: 0x3a3036, side: THREE.DoubleSide }), false, true);
      add(ribbon(s * w, 1.5, s * (w + 1.3), 1.2, 10, i => (i % 6 < 2 ? 0xff7a1a : 0x3a3036)), bas({ vertexColors: true, side: THREE.DoubleSide }));
      add(ribbon(s * (w + 1.3), 1.2, s * (w + 7), -3, 10), lam({ color: 0x241d22, side: THREE.DoubleSide }), false, true);
    }
    /* 점프대 */
    for (const j of track.jumps) buildJumpRamp(j, '#ff7a2a', '#2a1a1a', '점프!', '#c9421a');
    /* 멀리 큰 화산과 연기 */
    const cone = SK.merge([SK.part(new THREE.ConeGeometry(150, 170, 10), 0x2a2026, 0, 80, 0, 0, 0, 0, 1, 1, 1), SK.part(new THREE.ConeGeometry(42, 30, 10), 0xff5a1a, 0, 158, 0), SK.part(new THREE.ConeGeometry(22, 16, 8), 0xffd060, 0, 172, 0)]);
    for (const [px, pz, s] of [[cx - 520, cz - 420, 1.1], [cx + 560, cz + 380, .85]]) { const m = add(cone, lam({ vertexColors: true, flatShading: true }), false, false); m.position.set(px, 0, pz); m.scale.setScalar(s); }
    const smoke = cloudPuff(0x3a3038), sm = [{ x: cx - 520, y: 215, z: cz - 420, s: 3.2, r: 0 }, { x: cx - 440, y: 245, z: cz - 380, s: 4.2, r: 1 }, { x: cx + 560, y: 155, z: cz + 380, s: 2.6, r: 2 }];
    scatter(smoke, new THREE.MeshLambertMaterial({ color: 0x4a3f48, emissive: 0x2a1414, fog: false }), sm, false);
    /* 흑요석 바위와 검은 나무 */
    const rock = SK.merge([SK.part(new THREE.ConeGeometry(1.7, 3.6, 5), 0x2a2228, 0, 1.6, 0, 0, .4), SK.part(new THREE.ConeGeometry(1.1, 2.4, 5), 0x37292f, 1.2, 1, .5, 0, .2)]);
    scatter(rock, flat(), onL(spots(170, w + 5, w + 80, .7, 2.2, 5)), true);
    const tree = SK.merge([SK.part(new THREE.CylinderGeometry(.2, .45, 4.4, 5), 0x1e181c, 0, 2.2, 0), SK.part(new THREE.CylinderGeometry(.12, .2, 2.4, 5), 0x1e181c, .7, 3.2, 0, 0, 0, -.7), SK.part(new THREE.CylinderGeometry(.12, .2, 2.2, 5), 0x1e181c, -.7, 3.6, 0, 0, 0, .7), SK.part(new THREE.CylinderGeometry(.09, .14, 1.8, 5), 0x1e181c, .3, 4.6, .3, .5)]);
    scatter(tree, flat(), onL(spots(46, w + 5, w + 26, .8, 1.5, 6)));
    /* 용암 폭포 (길 옆 바위에서 흘러내림) */
    const fallTex = SK.canvasTex(64, 256, (c, W, H) => { c.fillStyle = '#ff5a12'; c.fillRect(0, 0, W, H); for (let i = 0; i < 40; i++) { c.fillStyle = `rgba(255,${190 + R() * 50 | 0},90,${.3 + R() * .4})`; c.fillRect(R() * W, R() * H, 4 + R() * 10, 18 + R() * 40); } }, true);
    for (const f of [.12, .50, .92]) { const s = f * track.L, m = add(new THREE.PlaneGeometry(5, 13), bas({ map: fallTex, transparent: true, opacity: .92, side: THREE.DoubleSide }), false, false); const p = track.at(s, (R() > .5 ? 1 : -1) * (w + 7)); m.position.set(p.x, 4, p.z); m.rotation.y = p.h + Math.PI / 2; }
    anim.push(dt => { fallTex.offset.y += dt * .7; });
    /* 떠오르는 불티 */
    const el = new THREE.PlaneGeometry(.22, .22), en = 150, eim = new THREE.InstancedMesh(el, bas({ color: 0xffb040, side: THREE.DoubleSide, transparent: true, opacity: .9, blending: THREE.AdditiveBlending, fog: false }), en), eo = new THREE.Object3D(), es = [];
    for (let i = 0; i < en; i++) { es.push([R() * 46, R() * 16, R() * 46, R() * 6, 1 + R() * 2]); eim.setColorAt(i, new THREE.Color([0xffb040, 0xff6a1a, 0xffe08a][i % 3])); } eim.frustumCulled = false; g.add(eim); let et = 0; const md = (a, b) => ((a % b) + b) % b;
    anim.push((dt, cam) => { et += dt; const p = cam.position; es.forEach((l, i) => { eo.position.set(p.x - 23 + md(l[0] + Math.sin(et * .8 + i) * 3 - p.x, 46), p.y - 3 + md(l[1] + et * l[4] * 2.2 - p.y, 16), p.z - 23 + md(l[2] + et * .8 - p.z, 46)); eo.rotation.set(et * 2 + l[3], et + l[3], 0); eo.updateMatrix(); eim.setMatrixAt(i, eo.matrix); }); eim.instanceMatrix.needsUpdate = true; });
  }
  function nsT(t, col) { return SK.canvasTex(512, 160, (c, W, H) => { c.fillStyle = '#150d38'; c.fillRect(0, 0, W, H); c.strokeStyle = col; c.lineWidth = 8; c.strokeRect(12, 12, W - 24, H - 24); c.font = '82px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.shadowColor = col; c.shadowBlur = 24; c.fillStyle = '#fff'; c.fillText(t, W / 2, H / 2 + 4); c.shadowBlur = 0; c.fillStyle = col; c.globalAlpha = .55; c.fillText(t, W / 2, H / 2 + 4); }); }

  scene.add(g);
  return {
    group: g, sun, night, theme, light,
    update(dt, cam, f, raceT) {
      for (const a of anim) a(dt, cam);
      sun.target.position.set(f.x, f.y, f.z); sun.position.copy(sun.target.position).add(sunOff);
      if (geyserVis.length) {
        const rt = raceT || 0;
        for (const v of geyserVis) {
          const st = track.geyserState(v.gs, rt);
          if (st.st === 0) { v.ring.visible = v.col.visible = v.core.visible = false; }
          else if (st.st === 1) {
            v.ring.visible = true; v.col.visible = v.core.visible = false;
            v.ring.material.opacity = .3 + .6 * Math.abs(Math.sin(rt * 16 + v.gs.phase));
            const sc = .75 + .45 * st.k; v.ring.scale.set(sc, sc, sc);
          } else {
            v.ring.visible = true; v.ring.material.opacity = .95; v.ring.scale.set(1.3, 1.3, 1.3);
            v.col.visible = v.core.visible = true;
            const k = Math.min(1, st.k * 5), w1 = 1 + .22 * Math.sin(rt * 30 + v.gs.phase), w2 = 1 + .22 * Math.cos(rt * 26);
            v.col.scale.set(w1, k, w2); v.col.position.y = 5 * k; v.core.scale.set(1, k * 1.1, 1); v.core.position.y = 6 * k;
          }
        }
      }
    },
    dispose() {
      scene.remove(g); g.traverse(o => { if (o.geometry) o.geometry.dispose(); if (o.material) { if (o.material.map) o.material.map.dispose(); o.material.dispose(); } if (o.isInstancedMesh) o.dispose(); }); sun.dispose();
      if (g.userData.landAt) delete g.userData.landAt;
    },
  };
};
const vcPole = new THREE.MeshLambertMaterial({ color: 0x3a2f80 });
})();

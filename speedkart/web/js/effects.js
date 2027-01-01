/* 효과: 입자(스파크·연기·폭발), 타이어 자국, 속도선 (0.1.6 - 노면 먼지·드리프트 불꽃 강화) */
(() => {
const VS = 'attribute vec3 aC;attribute float aS;attribute float aA;uniform float uH;varying vec3 vC;varying float vA;void main(){vC=aC;vA=aA;vec4 p=modelViewMatrix*vec4(position,1.);gl_Position=projectionMatrix*p;gl_PointSize=aS*uH/max(.5,-p.z);}';
const FS = 'varying vec3 vC;varying float vA;void main(){float d=length(gl_PointCoord-.5)*2.;if(d>1.)discard;gl_FragColor=vec4(vC,vA*smoothstep(1.,.35,d));\n#include <colorspace_fragment>\n}';
class Pool {
  constructor(n, add) {
    this.n = n; this.i = 0; this.p = Array.from({ length: n }, () => ({ life: 0 })); const g = this.geo = new THREE.BufferGeometry(); const at = (k, s) => { const a = new THREE.BufferAttribute(new Float32Array(n * s), s); a.setUsage(THREE.DynamicDrawUsage); g.setAttribute(k, a); return a.array; };
    this.P = at('position', 3); this.C = at('aC', 3); this.S = at('aS', 1); this.A = at('aA', 1);
    this.mat = new THREE.ShaderMaterial({ vertexShader: VS, fragmentShader: FS, transparent: true, depthWrite: false, blending: add ? THREE.AdditiveBlending : THREE.NormalBlending, uniforms: { uH: { value: 600 } } });
    this.o = new THREE.Points(g, this.mat); this.o.frustumCulled = false; this.o.renderOrder = 5; this.c = new THREE.Color();
  }
  add(x, y, z, vx, vy, vz, life, size, color, grow = 0, grav = 0, alpha = 1) { const q = this.p[this.i]; this.i = (this.i + 1) % this.n; Object.assign(q, { x, y, z, vx, vy, vz, life, max: life, size, grow, grav, alpha, f: this.floor || 0 }); this.c.set(color); q.r = this.c.r; q.g = this.c.g; q.b = this.c.b; }
  update(dt) {
    for (let i = 0; i < this.n; i++) { const q = this.p[i]; if (q.life <= 0) { this.A[i] = 0; this.S[i] = 0; continue; } q.life -= dt; q.vy -= q.grav * dt; q.x += q.vx * dt; q.y += q.vy * dt; q.z += q.vz * dt; if (q.y < q.f + .05) { q.y = q.f + .05; q.vy *= -.4; } q.size += q.grow * dt; const j = i * 3; this.P[j] = q.x; this.P[j + 1] = q.y; this.P[j + 2] = q.z; this.C[j] = q.r; this.C[j + 1] = q.g; this.C[j + 2] = q.b; this.S[i] = q.size; this.A[i] = Math.max(0, q.life / q.max) * q.alpha; }
    for (const k in this.geo.attributes) this.geo.attributes[k].needsUpdate = true;
  }
}
/* 드리프트 단계별 불꽃 색: 0단계 회청, 1단계 파랑, 2단계 주황 */
const SPARK = [[0xa8c4dd, 0xd8ecff], [0x39b6ff, 0xa8ecff], [0xff8a1f, 0xffe07a, 0xffffff]], R = () => Math.random() - .5;
SK.Effects = class {
  constructor(scene, night) {
    this.scene = scene; this.fire = new Pool(560, true); this.smoke = new Pool(340, false); this.g = new THREE.Group(); this.g.add(this.fire.o, this.smoke.o); scene.add(this.g); this.night = night; this.density = 1;
    const n = this.sn = 1100; this.si = 0; const g = this.sg = new THREE.BufferGeometry(); this.sp = new Float32Array(n * 18); const a = new THREE.BufferAttribute(this.sp, 3); a.setUsage(THREE.DynamicDrawUsage); g.setAttribute('position', a);
    this.skid = new THREE.Mesh(g, new THREE.MeshBasicMaterial({ color: night ? 0x08061a : 0x1c222e, transparent: true, opacity: .42, depthWrite: false, side: THREE.DoubleSide, polygonOffset: true, polygonOffsetFactor: -5, polygonOffsetUnits: -5 })); this.skid.frustumCulled = false; this.g.add(this.skid); this.last = new Map(); this.acc = 0; this.floor = 0;
    /* 바람 줄기: 제자리에 떠 있어서 빨리 달릴수록 빠르게 스쳐 지나감 */
    this.wn = 34; this.wind = new THREE.InstancedMesh(new THREE.BoxGeometry(.045, .045, 1), new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0, depthWrite: false, fog: false }), this.wn); this.wind.frustumCulled = false; this.wind.visible = false; this.g.add(this.wind); this.ws = []; this.wo = new THREE.Object3D();
  }
  skidQuad(a, b, hx, hz) { const ys = [a.y, a.y, b.y, b.y]; const w = .17, p = this.sp, o = this.si * 18; this.si = (this.si + 1) % this.sn; const v = [[a.x - hx * w, a.z - hz * w], [a.x + hx * w, a.z + hz * w], [b.x - hx * w, b.z - hz * w], [b.x + hx * w, b.z + hz * w]]; [0, 1, 2, 1, 3, 2].forEach((q, i) => { p[o + i * 3] = v[q][0]; p[o + i * 3 + 1] = ys[q] + .075; p[o + i * 3 + 2] = v[q][1]; }); this.skDirty = true; }
  /* floor: 지금 뿌리는 입자의 바닥 높이 (언덕에서 땅 밑으로 꺼지지 않게) */
  burst(x, z, colors, n, sp, y = 1) { y += this.floor; this.fire.floor = this.smoke.floor = this.floor; n = Math.max(2, Math.round(n * this.density)); for (let i = 0; i < n; i++) this.fire.add(x, y, z, R() * sp, Math.random() * sp * .7, R() * sp, .35 + Math.random() * .5, .5 + Math.random() * .6, colors[i % colors.length], -.4, 14); }
  blast(x, z) { this.burst(x, z, [0xffd23f, 0xff6a2a, 0xffffff], 46, 22); for (let i = 0; i < 18 * this.density; i++) this.smoke.add(x + R() * 2, this.floor + 1, z + R() * 2, R() * 9, 2 + Math.random() * 5, R() * 9, .9, 1.6, 0x55586a, 3, 0, .6); }
  /* 부스터 발동: 색깔별 화염 폭발 */
  boostBurst(x, z, kind) {
    const cols = kind === 'mini' ? [0xff8a2a, 0xffd36b, 0xffffff] : kind === 'instant' ? [0xffd23f, 0xffb347, 0xffffff] : kind === 'pad' ? [0x35f0ff, 0x9ff8ff, 0xffffff] : [0x2f9bff, 0x9fe8ff, 0xffffff];
    this.burst(x, z, cols, kind === 'nitro' ? 30 : 18, kind === 'nitro' ? 18 : 13, .9);
  }
  update(dt, karts, me, H) {
    this.acc += dt; const tick = this.acc > 1 / 50; if (tick) this.acc = 0;
    if (dt > 0) for (const k of karts) {
      const mesh = k.mesh; if (!mesh) continue; const x = mesh.position.x, z = mesh.position.z, h = mesh.rotation.y, fx = Math.sin(h), fz = Math.cos(h), rx = -fz, rz = fx, near = Math.hypot(x - me.x, z - me.z) < 90, Y = k.y; this.fire.floor = this.smoke.floor = Y;
      const mark = !k.air && (k.drift || (k.spin > 0 && k.spinKind === 'spin') || (k.boostT > 0 && k.v < 30 && k.v > 3)); let l = this.last.get(k);
      const w = [-1, 1].map(s => ({ x: x - fx * 1.05 + rx * s * 1.04, y: Y - (k.incline || 0) * 1.05, z: z - fz * 1.05 + rz * s * 1.04 }));
      if (mark && near) { if (l && Math.hypot(w[0].x - l[0].x, w[0].z - l[0].z) > .55) { const dx = w[0].x - l[0].x, dz = w[0].z - l[0].z, d = Math.hypot(dx, dz); if (d < 6) for (let i = 0; i < 2; i++) this.skidQuad(l[i], w[i], -dz / d, dx / d); this.last.set(k, w); } else if (!l) this.last.set(k, w); } else if (l) this.last.delete(k);
      if (!near || !tick) continue; const vx = Math.sin(k.m) * k.v, vz = Math.cos(k.m) * k.v;
      /* 드리프트 불꽃: 단계마다 색·크기·개수 차별화 */
      if (k.drift && !k.air) { const c = SPARK[k.stage], n = k.stage === 2 ? 4 : k.stage === 1 ? 2 : 1, sz = k.stage === 2 ? .58 : k.stage === 1 ? .4 : .22; for (const p of w) { for (let i = 0; i < n; i++) this.fire.add(p.x, Y + .18, p.z, vx * .55 + R() * 7, 2 + Math.random() * (k.stage === 2 ? 7 : 5), vz * .55 + R() * 7, .22 + Math.random() * .3, sz * (.8 + Math.random() * .5), c[i % c.length], -.4, 16); if (k.stage) this.fire.add(p.x, Y + .25, p.z, vx, 0, vz, .07, k.stage === 2 ? 2.4 : 1.6, c[0], 0, 0, .6); this.smoke.add(p.x, Y + .3, p.z, vx * .25 + R() * 2, .8, vz * .25 + R() * 2, .5, .7, this.night ? 0xa79bd8 : 0xffffff, 2.6, 0, .35); } }
      /* 길 밖 먼지 */
      if (k.off && Math.abs(k.v) > 6) this.smoke.add(x - fx * 1.4 + R(), Y + .3, z - fz * 1.4 + R(), vx * .3 + R() * 3, 1.5, vz * .3 + R() * 3, .6, .9, this.night ? 0x6b5fa5 : 0xe8cf8f, 2.4, 0, .5);
      /* 노면별 파티클: 빙판 눈보라 · 모래 먼지 · 구름 안개 · 용암 불티 */
      const sf = SK.surfInfo(k.surf || 'asphalt'), fast = Math.abs(k.v);
      if (sf.dust && fast > 8 && !k.air) {
        const rate = this.density;
        if (sf.dust === 'snow') { for (const p of w) if (Math.random() < rate * .9) this.smoke.add(p.x, Y + .14, p.z, vx * .35 + R() * 5, 1.2 + Math.random() * 2.4, vz * .35 + R() * 5, .45 + Math.random() * .35, .55 + Math.random() * .5, 0xffffff, 1.8, 1.5, .62); }
        else if (sf.dust === 'sand') { if (Math.random() < rate) this.smoke.add(x - fx * 1.6 + R() * 1.2, Y + .25, z - fz * 1.6 + R() * 1.2, vx * .28 + R() * 4, 1.4 + Math.random() * 2.2, vz * .28 + R() * 4, .55 + Math.random() * .3, .9 + Math.random() * .7, 0xd9b06a, 2.6, 1.2, .5); if (Math.random() < rate * .5) this.fire.add(x + R() * 2, Y + .2, z + R() * 2, vx * .4 + R() * 5, 2 + Math.random() * 3, vz * .4 + R() * 5, .3, .2, 0xf0d090, -.2, 8, .6); }
        else if (sf.dust === 'mist') { if (Math.random() < rate * .9) for (const p of w) this.smoke.add(p.x + R(), Y + .1, p.z + R(), vx * .2 + R() * 2.5, .6 + Math.random() * 1.6, vz * .2 + R() * 2.5, .6 + Math.random() * .4, .8 + Math.random() * .6, 0xffffff, 2.2, -.4, .42); }
        else if (sf.dust === 'ember') { if (Math.random() < rate) for (const p of w) this.fire.add(p.x, Y + .14, p.z, vx * .3 + R() * 5, 2.2 + Math.random() * 4, vz * .3 + R() * 5, .4 + Math.random() * .35, .3 + Math.random() * .35, Math.random() < .5 ? 0xff8a1f : 0xffd35a, -.3, -6, .9); }
      }
      /* 부스터 화염 꼬리 */
      if (k.boostT > 0) { const c = k.boostKind === 'mini' ? [0xff8a2a, 0xffd36b] : k.boostKind === 'instant' ? [0xffd23f, 0xfff0a0] : k.boostKind === 'pad' ? [0x35f0ff, 0xa8f8ff] : [0x2f9bff, 0x9fe8ff, 0xffffff]; for (const s of [-1, 1]) this.fire.add(x - fx * 2.6 + rx * s * .38, Y + .8, z - fz * 2.6 + rz * s * .38, vx * .45 + R() * 3, R() * 2, vz * .45 + R() * 3, .24, k.boostKind === 'nitro' ? 1.0 : .75, c[Math.random() * c.length | 0], -1.6); }
    }
    this.fire.mat.uniforms.uH.value = this.smoke.mat.uniforms.uH.value = H; this.fire.update(dt); this.smoke.update(dt); if (this.skDirty) { this.sg.attributes.position.needsUpdate = true; this.skDirty = false; }
  }
  streaks(k, power) {
    const w = this.wind; w.visible = power > .03; if (!w.visible) { this.ws.length = 0; return; } const fx = Math.sin(k.m), fz = Math.cos(k.m), rx = -fz, rz = fx, K = k.mesh.position, o = this.wo; w.material.opacity = .5 * Math.min(1, power);
    for (let i = 0; i < this.wn; i++) { let s = this.ws[i]; const d = s ? (s.x - K.x) * fx + (s.z - K.z) * fz : -99; if (d < -9 || d > 75) { const a = s ? 45 + Math.random() * 25 : Math.random() * 70, l = (Math.random() < .5 ? -1 : 1) * (3.5 + Math.random() * 9); s = this.ws[i] = { x: K.x + fx * a + rx * l, y: K.y + .6 + Math.random() * 6.5, z: K.z + fz * a + rz * l, h: k.m }; } o.position.set(s.x, s.y, s.z); o.rotation.set(0, s.h, 0); o.scale.set(1, 1, 2 + 5 * power); o.updateMatrix(); w.setMatrixAt(i, o.matrix); }
    w.instanceMatrix.needsUpdate = true;
  }
  dispose() { this.scene.remove(this.g); this.g.traverse(o => { if (o.geometry) o.geometry.dispose(); if (o.material) o.material.dispose(); }); }
};
/* 화면 위 속도선 */
SK.drawLines = (cv, power) => {
  const c = cv.getContext('2d'), W = cv.width, H = cv.height; if (cv._on || power > .02) c.clearRect(0, 0, W, H); cv._on = power > .02; if (!cv._on) return;
  const n = 52 * power | 0, D = Math.hypot(W, H) / 2;
  if (power > .5) { const q = c.createRadialGradient(W / 2, H / 2, D * .52, W / 2, H / 2, D); q.addColorStop(0, 'rgba(255,255,255,0)'); q.addColorStop(1, `rgba(190,240,255,${.34 * (power - .5)})`); c.fillStyle = q; c.fillRect(0, 0, W, H); }
  c.fillStyle = `rgba(255,255,255,${Math.min(.62, .25 + .4 * power)})`;
  for (let i = 0; i < n; i++) { const a = Math.random() * 6.283, r0 = D * (.56 + Math.random() * .25), w = .004 + Math.random() * .008, x = W / 2, y = H * .5; c.beginPath(); c.moveTo(x + Math.cos(a) * r0, y + Math.sin(a) * r0); c.lineTo(x + Math.cos(a - w) * D * 1.1, y + Math.sin(a - w) * D * 1.1); c.lineTo(x + Math.cos(a + w) * D * 1.1, y + Math.sin(a + w) * D * 1.1); c.fill(); }
};
})();

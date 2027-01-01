/* 아이템전: 상자, 아이템 5종 */
(() => {
const U = SK.U, I = SK.CFG.ITEM;
SK.ITEMS = {
  banana:  { name: '바나나 함정' }, missile: { name: '추적 미사일' }, shield: { name: '방어 실드' },
  boost:   { name: '순간 부스터' }, ufo:     { name: '우주선 감속' },
};
/* 순위별로 나올 확률이 다름 (앞 순위는 방어, 뒤 순위는 공격·부스터) */
const ODDS = { first: { banana: 5, shield: 4, missile: 1, boost: 1, ufo: 1 }, mid: { banana: 2, shield: 2, missile: 4, boost: 3, ufo: 2 }, last: { banana: 1, shield: 1, missile: 4, boost: 5, ufo: 3 } };

SK.Items = class {
  constructor(race, group, seed) {
    this.race = race; this.g = group; this.r = U.rng(seed); this.boxes = []; this.bananas = []; this.missiles = []; this.pending = [];
    const T = race.track, rows = Math.round(T.L / 260);
    for (let q = 0; q < rows; q++) { let s = T.L * (q + .55) / rows; for (let t = 0; t < 30 && (Math.abs(T.curv(s)) > .008 || T.jumps.some(j => { const a = T.wrap(s - j.s + 12); return a < j.len + 70; })); t++) s += 5; for (let i = 0; i < 5; i++) { const lat = (i - 2) * T.half * .36, p = T.at(s, lat); this.boxes.push({ s: T.wrap(s), lat, x: p.x, y: p.y, z: p.z, off: 0 }); } }
    if (group) this.visuals();
  }
  visuals() {
    const tex = SK.canvasTex(128, 128, (c, w) => { const g = c.createLinearGradient(0, 0, w, w); g.addColorStop(0, '#ffcf3f'); g.addColorStop(1, '#ff7a45'); c.fillStyle = g; c.fillRect(0, 0, w, w); c.strokeStyle = '#fff'; c.lineWidth = 12; c.strokeRect(6, 6, w - 12, w - 12); c.fillStyle = '#fff'; c.beginPath(); c.moveTo(76, 18); c.lineTo(36, 70); c.lineTo(60, 70); c.lineTo(50, 110); c.lineTo(94, 54); c.lineTo(68, 54); c.closePath(); c.fill(); });
    this.im = new THREE.InstancedMesh(new THREE.RoundedBoxGeometry(1.9, 1.9, 1.9, 2, .25), new THREE.MeshLambertMaterial({ map: tex, emissive: 0x553311 }), this.boxes.length); this.im.castShadow = true; this.im.frustumCulled = false; this.g.add(this.im); this.o = new THREE.Object3D();
    const P = SK.part, bp = []; for (let i = 0; i < 4; i++) { const a = i * 1.571; bp.push(P(new THREE.CapsuleGeometry(.2, .75, 3, 6), i & 1 ? 0xffe14a : 0xffd21f, Math.cos(a) * .55, .22, Math.sin(a) * .55, 0, -a, 1.25)); } bp.push(P(new THREE.ConeGeometry(.34, .75, 7), 0xffe14a, 0, .6), P(new THREE.SphereGeometry(.12, 6, 5), 0x6b4a1f, 0, .98)); this.bGeo = SK.merge(bp);
    const mp = [P(new THREE.CapsuleGeometry(.36, 1.3, 4, 12), 0xff4b3e, 0, 0, 0, Math.PI / 2), P(new THREE.SphereGeometry(.37, 12, 8), 0xffffff, 0, 0, .72), P(new THREE.CylinderGeometry(.38, .38, .18, 12), 0x14264d, 0, 0, -.3, Math.PI / 2)]; for (let i = 0; i < 4; i++) mp.push(P(new THREE.BoxGeometry(.08, .55, .5), 0xffc400, Math.cos(i * 1.571 + .785) * .45, Math.sin(i * 1.571 + .785) * .45, -.75, 0, 0, i * 1.571 - .785)); this.mGeo = SK.merge(mp);
  }
  roll(k) {
    const n = this.race.karts.length, o = ODDS[k.rank === 1 ? 'first' : k.rank === n ? 'last' : 'mid'], keys = Object.keys(o); if (n === 1) return this.r() < .7 ? 'boost' : 'banana';
    let t = this.r() * keys.reduce((a, q) => a + o[q], 0); for (const q of keys) if ((t -= o[q]) <= 0) return q; return 'boost';
  }
  use(k) {
    const it = k.items.shift(); if (!it) return; const race = this.race, T = race.track;
    race.emit(k, 'use', it);
    if (it === 'boost') { k.boost(I.boostTime, 'nitro'); race.emit(k, 'boost'); }
    else if (it === 'shield') { k.shield = I.shieldTime; race.emit(k, 'shield'); }
    else if (it === 'banana') { const s = k.s - 4.5, lat = U.clamp(k.lat, -T.half, T.half), p = T.at(s, lat), b = { s: T.wrap(s), lat, x: p.x, y: T.ground(s), z: p.z, by: k, t: 0 }; if (this.g) { b.m = new THREE.Mesh(this.bGeo, SK.toon()); b.m.castShadow = true; b.m.position.set(p.x, b.y, p.z); this.g.add(b.m); } this.bananas.push(b); if (this.bananas.length > 14) this.kill(this.bananas, 0); race.emit(k, 'drop'); }
    else if (it === 'missile') { const tg = race.karts.filter(q => q.dist > k.dist && !q.finish).sort((a, b) => a.dist - b.dist)[0] || null, m = { by: k, tg, dist: k.dist + 3, lat: k.lat, t: 0, m: null }; if (this.g) { m.m = new THREE.Mesh(this.mGeo, SK.toon()); m.m.castShadow = true; this.g.add(m.m); } this.missiles.push(m); race.emit(k, 'launch'); if (tg) race.emit(tg, 'warn'); }
    else if (it === 'ufo') { const tg = race.karts.filter(q => q !== k && !q.finish).sort((a, b) => a.rank - b.rank)[0]; if (tg) { race.emit(tg, 'ufoWarn'); this.pending.push({ k: tg, t: .8 }); } }
  }
  kill(list, i) { const o = list.splice(i, 1)[0]; if (o.m && this.g) this.g.remove(o.m); }
  /* 경기 종료·트랙 전환 시 이 경기에서 만든 지오메트리·재질·그림을 되돌려 줌 */
  dispose() {
    if (this.im) { if (this.g) this.g.remove(this.im); this.im.geometry.dispose(); if (this.im.material) { if (this.im.material.map) this.im.material.map.dispose(); this.im.material.dispose(); } this.im = null; }
    for (const m of [this.bananas, this.missiles]) { for (const o of m) if (o.m && this.g) this.g.remove(o.m); m.length = 0; }
    if (this.bGeo) { this.bGeo.dispose(); this.bGeo = null; } if (this.mGeo) { this.mGeo.dispose(); this.mGeo = null; }
    this.pending.length = 0; this.boxes.length = 0;
  }

  step(dt) {
    const race = this.race, T = race.track, gap = (a, b) => { let d = Math.abs(T.wrap(a) - T.wrap(b)); return Math.min(d, T.L - d); };
    for (const b of this.boxes) { if (b.off > 0) { b.off -= dt; continue; } for (const k of race.karts) { const dx = k.x - b.x, dz = k.z - b.z; if (dx * dx + dz * dz < 6.5) { b.off = I.boxRespawn; race.emit(k, 'box', b); if (k.items.length < I.slots && !k.finish) { k.items.push(this.roll(k)); race.emit(k, 'got'); } break; } } }
    for (let i = this.bananas.length - 1; i >= 0; i--) { const b = this.bananas[i]; b.t += dt; for (const k of race.karts) { if (k === b.by && b.t < 1.2) continue; const dx = k.x - b.x, dz = k.z - b.z; if (dx * dx + dz * dz < 3.2 && k.y - b.y < 1.4) { k.hit('spin', race); this.kill(this.bananas, i); break; } } }
    for (let i = this.missiles.length - 1; i >= 0; i--) {
      const m = this.missiles[i]; m.t += dt; m.dist += I.missileSpeed * dt; let done = m.t > (m.tg ? 9 : 2.6);
      if (m.tg) { const d = m.tg.dist - m.dist; if (d < 60) m.lat += (m.tg.lat - m.lat) * Math.min(1, 5 * dt); else m.lat *= 1 - Math.min(1, 2 * dt); if (d < 1.5) { m.tg.hit('blast', race); done = true; } if (m.tg.finish) done = true; }
      else for (const k of race.karts) if (k !== m.by && Math.abs(k.dist - m.dist) < 2.5 && Math.abs(k.lat - m.lat) < 2.2) { k.hit('blast', race); done = true; break; }
      const p = T.at(m.dist, m.lat, m.p || (m.p = {})); m.x = p.x; m.z = p.z; if (m.m) { m.m.position.set(p.x, T.ground(m.dist) + 1, p.z); m.m.rotation.set(0, p.h, m.t * 9); }
      if (done) this.kill(this.missiles, i);
    }
    for (let i = this.pending.length - 1; i >= 0; i--) { const q = this.pending[i]; if ((q.t -= dt) <= 0) { if (!q.k.finish) q.k.hit('slow', race); this.pending.splice(i, 1); } }
    this.gap = gap;
  }
  /* 경쟁 카트용: 상자 쪽으로 가고 바나나는 피함 */
  advise(k, lane, d) {
    const T = this.race.track; let best = null, bd = 60;
    if (k.items.length < I.slots) for (const b of this.boxes) { if (b.off > .5) continue; const a = T.wrap(b.s - k.s); if (a > 6 && a < bd + Math.abs(b.lat - k.lat) * -1.5) { best = b; bd = a + Math.abs(b.lat - k.lat) * 1.5; } }
    if (best) lane = best.lat;
    for (const b of this.bananas) { const a = T.wrap(b.s - k.s); if (a < 34 && Math.abs(b.lat - lane) < 2.4 && d.L.wobble < 1) lane = b.lat + (b.lat > 0 ? -3.6 : 3.6); }
    return lane;
  }
  aiReady(k, curve) { const it = k.items[0], race = this.race; if (it === 'boost') return Math.abs(curve) < .007; if (it === 'banana') return race.karts.some(q => q !== k && k.dist - q.dist > 4 && k.dist - q.dist < 45); if (it === 'shield') return k.rank <= 2 || this.missiles.some(m => m.tg === k); if (it === 'missile') return k.rank > 1; return true; }
  draw(t) { if (!this.im) return; this.boxes.forEach((b, i) => { const s = b.off > 0 ? Math.max(0, 1 - b.off * 4) : 1; this.o.position.set(b.x, b.y + 1.45 + Math.sin(t * 2.6 + i) * .18, b.z); this.o.rotation.set(.4, t * 1.6 + i, .3); this.o.scale.setScalar(Math.max(.001, s)); this.o.updateMatrix(); this.im.setMatrixAt(i, this.o.matrix); }); this.im.instanceMatrix.needsUpdate = true; }
};

/* ============ 유물 타임어택: 회전하는 황금/청록 유물 상자 ============ */
SK.Relics = class {
  constructor(race, group, seed) {
    this.race = race; this.g = group; this.r = U.rng(seed || 7); this.boxes = [];
    const T = race.track, M = SK.CFG.MODE, n = M.relicCount;
    for (let i = 0; i < n; i++) {
      let f = (i + .55) / n;
      /* 부스터 패드·점프대 근처는 피해서 배치 */
      for (let q = 0; q < 8; q++) { const s0 = f * T.L; const bad = (T.pads || []).some(pd => { const d = Math.abs(T.wrap(pd.s - s0)); return Math.min(d, T.L - d) < 18; }) || T.jumps.some(j => { const a = T.wrap(s0 - j.s + 10); return a < j.len + 26; }); if (!bad) break; f = (f + .025) % 1; }
      const s = T.wrap(f * T.L), nz = T.narrowAt(s), maxLat = nz ? nz.w * .45 : T.half * .72;
      const lat = (i % 4 === 3) ? 0 : (i % 2 ? 1 : -1) * maxLat * .62, p = T.at(s, lat);
      this.boxes.push({ s, lat, x: p.x, y: T.ground(s), z: p.z, off: 0, phase: i * 1.3 });
    }
    if (group) this.visuals();
  }
  visuals() {
    const n = this.boxes.length;
    const gemG = new THREE.OctahedronGeometry(.82, 0); gemG.scale(1, 1.35, 1);
    const frameG = new THREE.TorusGeometry(1.15, .15, 8, 20); frameG.rotateX(Math.PI / 2);
    const coreG = new THREE.BoxGeometry(.9, .9, .9);
    this.gemM = new THREE.MeshLambertMaterial({ color: 0xffd23f, emissive: 0xcc8a00 });
    this.frameM = new THREE.MeshLambertMaterial({ color: 0x19e0c8, emissive: 0x0b8f80 });
    this.coreM = new THREE.MeshLambertMaterial({ color: 0x19c8d8, emissive: 0x0a6f88 });
    this.gem = new THREE.InstancedMesh(gemG, this.gemM, n); this.frame = new THREE.InstancedMesh(frameG, this.frameM, n); this.core = new THREE.InstancedMesh(coreG, this.coreM, n);
    for (const m of [this.gem, this.frame, this.core]) { m.frustumCulled = false; m.castShadow = true; this.g.add(m); }
    this.o = new THREE.Object3D();
  }
  step(dt) {
    const race = this.race, T = race.track, M = SK.CFG.MODE;
    for (const b of this.boxes) {
      if (b.off > 0) { b.off -= dt; continue; }
      for (const k of race.karts) {
        if (k.finish || k.elim) continue;
        const dx = k.x - b.x, dz = k.z - b.z; if (dx * dx + dz * dz > 8 || Math.abs(k.y - b.y) > 3.2) continue;
        b.off = M.relicRespawn;
        const cut = Math.round((M.relicCutMin + this.r() * (M.relicCutMax - M.relicCutMin)) * 10) / 10;
        race.relicCut(k, cut, b);
        break;
      }
    }
  }
  draw(t) {
    if (!this.gem) return;
    this.boxes.forEach((b, i) => {
      const alive = b.off <= 0, sc = alive ? 1 : Math.max(.001, 1 - b.off * 3.5), bob = Math.sin(t * 2.4 + b.phase) * .2, y = b.y + 1.5 + bob;
      this.o.position.set(b.x, y, b.z); this.o.rotation.set(0, t * 1.9 + b.phase, 0); this.o.scale.setScalar(sc); this.o.updateMatrix(); this.frame.setMatrixAt(i, this.o.matrix);
      this.o.position.set(b.x, y, b.z); this.o.rotation.set(.3, t * -2.6 + b.phase, .2); this.o.scale.setScalar(sc); this.o.updateMatrix(); this.core.setMatrixAt(i, this.o.matrix);
      this.o.position.set(b.x, y + .1, b.z); this.o.rotation.set(0, t * 3.1 + b.phase, 0); this.o.scale.setScalar(sc * (1 + .08 * Math.sin(t * 6 + b.phase))); this.o.updateMatrix(); this.gem.setMatrixAt(i, this.o.matrix);
    });
    this.gem.instanceMatrix.needsUpdate = true; this.frame.instanceMatrix.needsUpdate = true; this.core.instanceMatrix.needsUpdate = true;
  }
  dispose() {
    for (const [m, mat] of [[this.gem, this.gemM], [this.frame, this.frameM], [this.core, this.coreM]]) {
      if (!m) continue; if (this.g) this.g.remove(m); m.geometry.dispose(); if (m.dispose) m.dispose(); if (mat) mat.dispose();
    }
    this.gem = this.frame = this.core = null; this.boxes.length = 0;
  }
};
})();

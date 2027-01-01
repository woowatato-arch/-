/* 카트: 모양과 주행·드리프트 계산 (0.1.6 - 노면 마찰·재질 구분·고스트) */
(() => {
const U = SK.U, C = SK.CFG, KMH = 1 / 3.6;

/* ============ 주행 계산 ============
   m  : 실제로 나아가는 방향,  slip : 차체가 더 꺾인 각도,  h = m + slip : 차체 방향
   오른쪽 조향은 +1, 각도로는 감소 방향                                              */
SK.Kart = class {
  constructor(o) { Object.assign(this, { name: '', isPlayer: false, color: 0xffffff, char: 'tofu', speedMul: 1 }, o); this.reset(null, 0, 0); }
  reset(track, s, lat) {
    Object.assign(this, { x: 0, z: 0, m: 0, h: 0, slip: 0, v: 0, steer: 0, idx: 0, s: 0, lat: 0, dist: 0, lap: 0,
      drift: 0, driftT: 0, afterDrift: 0, boostT: 0, boostKind: '', nitro: 0, gauge: 0,
      hopT: 0, hopY: 0, instantWinT: 0, instantReady: false, combo: 0, comboT: 0, padCd: 0,
      draftT: 0, drafting: false, accelPrev: 0,
      y: 0, py: 0, vy: 0, air: false, airT: 0, incline: 0,
      suspY: 0, suspV: 0, rollV: 0, pitchV: 0,
      spin: 0, slow: 0, shield: 0, safe: 0, outT: 0, wrongT: 0, stuckT: 0, items: [], finish: null, laps: [], lapStart: 0, rank: 1, wrong: false, bump: 0, topSpeed: 0,
      /* 0.1.6 */ surf: 'asphalt', elim: 0, geyserCd: 0, kick: 0, relicT: 0 });
    if (track) this.place(track, s, lat);
    this.px = this.x; this.pz = this.z; this.ph = this.h;
  }
  place(track, s, lat) {
    const p = track.at(s, lat); this.x = p.x; this.z = p.z; this.m = this.h = p.h; this.slip = 0;
    this.idx = Math.floor(track.wrap(s) / track.ds) % track.N; track.locate(this); this.px = this.x; this.pz = this.z; this.ph = this.h;
    this.y = this.py = track.ground(this.s); this.vy = 0; this.air = false; this.airT = 0; this.incline = track.slope(this.s);
  }
  get kmh() { return Math.abs(this.v) * 3.6; }
  get stage() { return !this.drift ? 0 : this.driftT >= C.PHYS.miniOrangeHold ? 2 : this.driftT >= C.PHYS.miniBlueHold ? 1 : 0; }
  boost(t, kind) {
    const rank = { mini: 1, instant: 2, pad: 3, start: 3, nitro: 4 };
    const cur = this.boostT > 0 ? (rank[this.boostKind] || 1) : 0;
    const nxt = rank[kind] || 1;
    if (nxt < cur) return; // 더 약한 부스터로 덮어쓰지 않음 (중첩 폭주 방지)
    this.boostT = Math.max(this.boostT, t);
    this.boostKind = kind;
    this.suspV -= 1.4; // 출발 스쿼트 충격
  }

  /* 공격을 받음. 실드가 있으면 막음 */
  hit(kind, race) {
    if (this.safe > 0) return false;
    if (this.shield > 0) { this.shield = 0; this.safe = .6; race.emit(this, 'block'); return false; }
    if (kind === 'slow') { this.slow = C.ITEM.ufoTime; race.emit(this, 'slow'); return true; }
    this.spin = this.spinMax = kind === 'spin' ? C.ITEM.spinTime : C.ITEM.hitTime; this.spinKind = kind;
    this.drift = 0; this.boostT = 0; this.safe = this.spin + 1; race.emit(this, kind === 'spin' ? 'slip' : 'blast'); return true;
  }
  /* 용암 간헐천에 맞음: 위로 튕기고 잠시 느려짐 */
  knock(up, race) {
    if (this.safe > 0) return false;
    if (this.shield > 0) { this.shield = 0; this.safe = .6; race.emit(this, 'block'); return false; }
    this.vy = up || C.MODE.geyser.knockUp; this.air = true; this.airT = 0; this.y = Math.max(this.y, race.track.ground(this.s)) + .05;
    this.v *= .55; this.drift = 0; this.boostT = 0; this.spin = this.spinMax = .7; this.spinKind = 'blast';
    this.safe = 1.5; this.suspV -= 3; this.pitchV -= 2;
    race.emit(this, 'geyser'); return true;
  }
  respawn(race) {
    this.place(race.track, this.s, 0); this.v = 14; this.drift = 0; this.spin = 0; this.boostT = 0; this.outT = this.wrongT = this.stuckT = 0; this.safe = 1.6; this.wrong = false; this.air = false; this.vy = 0;
    race.emit(this, 'respawn');
  }

  step(dt, inp, race) {
    const P = C.PHYS, T = race.track, sf = SK.surfInfo(T.surfAt(this.s, this.lat)); this.surf = sf.id;
    this.px = this.x; this.pz = this.z; this.ph = this.h; this.py = this.y;
    for (const k of ['boostT', 'slow', 'shield', 'safe', 'afterDrift', 'bump', 'hopT', 'instantWinT', 'comboT', 'padCd', 'geyserCd']) this[k] = Math.max(0, this[k] - dt);
    if (this.comboT <= 0) this.combo = 0;
    if (this.instantWinT <= 0) this.instantReady = false;
    const spinning = this.spin > 0; if (spinning) this.spin = Math.max(0, this.spin - dt);
    const want = spinning ? 0 : U.clamp(inp.steer, -1, 1);
    this.steer += (want - this.steer) * Math.min(1, P.steerResponse * (0.55 + 0.45 * sf.grip) * dt);
    const off = Math.abs(this.lat) > T.half + 1.4, boosting = this.boostT > 0; this.off = off; this.brake = inp.brake > 0;

    /* 순간 부스터 (순부): 드리프트 해제 후 0.35초 안에 가속 재입력 시 발동 */
    const throttleEdge = inp.throttle > 0 && !this.accelPrev;
    this.accelPrev = inp.throttle > 0 ? 1 : 0;
    if (this.instantReady && this.instantWinT > 0 && throttleEdge && !spinning) {
      this.instantReady = false; this.instantWinT = 0;
      this.combo = Math.min(9, (this.combo || 0) + 1); this.comboT = 4.2;
      this.boost(P.instantTime, 'instant');
      race.emit(this, 'instant', this.combo);
    }

    /* 호핑 높이 계산 */
    this.hopY = this.hopT > 0 ? Math.sin((this.hopT / P.hopTime) * Math.PI) * P.hopHeight : 0;

    /* 속도 (부스터는 최댓값 하나만 적용 + 드래프트 +8% + 노면 보정) */
    let cap = P.maxSpeedKmh * KMH * this.speedMul * (this.drafting ? 1 + P.draftBonus : 1);
    if (boosting) {
      const bKmh = this.boostKind === 'mini' ? P.miniSpeedKmh : this.boostKind === 'instant' ? P.instantSpeedKmh : this.boostKind === 'pad' ? P.padSpeedKmh : P.boostSpeedKmh;
      cap = bKmh * KMH * (.5 + .5 * this.speedMul) * (race.mode === 'infinite' ? P.infiniteBoostMul : 1);
    } else if (this.drift) cap *= P.driftSpeedKeep;
    if (T.hilly) cap *= 1 - U.clamp(T.slope(this.s) * P.slopeEffect, -P.slopeMax, P.slopeMax);
    if (this.slow > 0) cap *= C.ITEM.ufoSlow;
    cap *= sf.speed;                                             // 모래·용암은 최고속 하락, 구름은 약간 상승
    if (off) cap = Math.min(cap, P.offroadKmh * KMH * (boosting ? 1.7 : 1));
    if (spinning) this.v -= this.v * 2.1 * dt;
    else if (inp.brake > 0) this.v = Math.max(this.v - P.brake * dt * (this.v > 0 ? 1 : .35), -P.reverseKmh * KMH);
    else if (inp.throttle > 0) {
      if (this.v < cap) this.v = Math.min(cap, this.v + ((P.accel + (boosting ? P.boostAccel : 0)) * (1 - Math.pow(Math.max(0, this.v) / cap, 2)) + 1.2) * dt);
    } else if (!boosting) this.v -= Math.sign(this.v) * Math.min(Math.abs(this.v), (P.coast + sf.drag) * dt);
    if (this.v > cap) this.v = Math.max(cap, this.v - (off ? P.offDecel : P.overDecel + sf.drag) * dt);

    /* 드리프트 시작(호핑 포함)과 끝 — 빙판에서는 조금 더 쉽게 미끄러짐 */
    if (!this.drift) {
      if (inp.drift && !spinning && Math.abs(want) > .3 && this.v > P.driftMinKmh * KMH * (sf.grip < .7 ? .85 : 1) && !off && !this.air) {
        this.drift = Math.sign(want); this.driftT = 0; this.hopT = P.hopTime;
        race.emit(this, 'drift'); race.emit(this, 'hop');
      }
    } else if (!inp.drift || spinning || this.v < P.driftMinKmh * KMH * .6) this.endDrift(race, !inp.drift && !spinning);

    /* 회전 */
    let slipTo = -this.steer * .07;
    const nmax = race.mode === 'infinite' ? P.infiniteMax : P.nitroMax;
    if (this.drift) {
      const before = this.stage; this.driftT += dt; if (this.stage > before) race.emit(this, 'charge' + this.stage);
      const sd = this.steer * this.drift, max = P.driftMaxAngleDeg * Math.PI / 180;
      this.m -= this.drift * P.driftTurnRate * sf.driftTurn * (.58 + .5 * sd) * dt;   // 반대로 꺾으면 거의 직진
      slipTo = -this.drift * max * (.7 + .3 * sd) * sf.slip;                            // 빙판은 차체가 더 많이 흐름
      if ((race.mode === 'speed' || race.mode === 'infinite') && this.nitro < nmax && !this.air) {
        const fill = race.mode === 'infinite' ? P.infiniteFillSec : P.nitroFillSec;
        this.gauge += dt / fill * U.clamp(Math.abs(this.slip) / max, 0, 1) * U.clamp(this.v / (P.maxSpeedKmh * KMH), 0, 1.15) * (race.mode === 'infinite' ? 1.8 : 1);
        while (this.gauge >= 1 && this.nitro < nmax) { this.nitro++; this.gauge = this.nitro >= nmax ? 0 : this.gauge - 1; race.emit(this, 'nitroReady'); }
      }
    } else if (!spinning) {
      const r = P.turnRate * (0.55 + 0.45 * sf.grip) * U.clamp(this.v / 11, -1, 1) * (1 + .4 * (1 - U.clamp(Math.abs(this.v) / (P.maxSpeedKmh * KMH), 0, 1)));
      this.m -= this.steer * r * dt * (this.air ? P.airSteer : 1);
      if (this.afterDrift > 0) this.m += this.slip * 1.6 * dt;             // 드리프트를 풀면 차체 쪽으로 살짝 끌려감
    }
    /* 무한 부스터: 가만히 있어도 게이지가 빠르게 차오름 */
    if (race.mode === 'infinite' && !this.air && !spinning) {
      if (this.nitro < nmax) {
        this.gauge += dt / P.infiniteFillSec * (this.drift ? 2.2 : 1);
        while (this.gauge >= 1 && this.nitro < nmax) { this.nitro++; this.gauge = this.nitro >= nmax ? 0 : this.gauge - 1; race.emit(this, 'nitroReady'); }
      }
      if (this.nitro > 0 && this.boostT <= 0 && this.v > 8) { this.nitro--; this.boost(P.nitroDuration * .9, 'nitro'); race.emit(this, 'boost'); }
    }
    this.slip += (U.clamp(slipTo, -P.driftMaxAngleDeg * Math.PI / 180 * 1.65, P.driftMaxAngleDeg * Math.PI / 180 * 1.65) - this.slip) * Math.min(1, P.slipResponse * (0.45 + 0.55 * sf.grip) * dt);
    this.m = U.ang(this.m); this.h = U.ang(this.m + this.slip);

    /* 이동 */
    this.x += Math.sin(this.m) * this.v * dt; this.z += Math.cos(this.m) * this.v * dt;
    const s0 = this.s; T.locate(this);
    let ds = this.s - s0; if (ds > T.L / 2) ds -= T.L; else if (ds < -T.L / 2) ds += T.L; this.dist += ds;
    this.topSpeed = Math.max(this.topSpeed, this.kmh);

    if (T.hilly) this.rise(dt, race);
    else if (this.air) { // 간헐천 등으로 튕겨 오른 경우 (평지 트랙)
      this.vy -= P.gravity * dt; this.y += this.vy * dt; this.airT += dt;
      if (this.y <= 0) { this.y = 0; this.air = false; this.vy = 0; this.suspV -= Math.min(3, 1 + this.airT * 3); if (this.airT > .2) race.emit(this, 'land', this.airT); }
    }

    /* 법선·접선 분리 벽 충돌 (반발계수 e=0.25), 좁은 다리에서는 한계 폭이 줄어듦 */
    if (T.wall) {
      const lim = T.limitAt ? T.limitAt(this.s) : T.wall - 1.2;
      if (Math.abs(this.lat) > lim) {
        const sd = Math.sign(this.lat), p = T.at(this.s, sd * lim);
        // 법선(안쪽 방향): tx, tz 기준으로 lat 반대 방향
        const nx = Math.cos(p.h) * sd, nz = -Math.sin(p.h) * sd;
        const tx = Math.sin(p.h), tz = Math.cos(p.h);
        let vx = Math.sin(this.m) * this.v, vz = Math.cos(this.m) * this.v;
        const vn = vx * nx + vz * nz, vt = vx * tx + vz * tz;
        this.x = p.x; this.z = p.z; this.lat = sd * lim;
        if (vn < 0) {
          const e = P.wallRestitution;
          const vnNew = -e * vn;
          const vtNew = vt * (1 - Math.min(0.18, Math.abs(vn) * 0.008));
          vx = tx * vtNew + nx * vnNew; vz = tz * vtNew + nz * vnNew;
          this.v = Math.max(0, Math.hypot(vx, vz));
          if (this.v > 1.5) this.m = Math.atan2(vx, vz);
          if (-vn > 5 && this.bump <= 0) {
            race.emit(this, 'wall', Math.min(1, -vn / 22));
            this.bump = .35; this.suspV -= 2.2;
            if (this.drift && -vn > 11) this.endDrift(race, false);
          }
        }
        this.v -= Math.sign(this.v) * Math.min(Math.abs(this.v), 6 * dt);
      }
    }

    /* 코스 복귀 안전장치 */
    const face = Math.cos(this.m - T.hd[this.idx]);
    const over = Math.abs(this.lat) - T.half;
    this.outT = over > T.def.soft ? this.outT + dt : 0;
    this.wrongT = face < -.25 && this.v > 3 ? this.wrongT + dt : 0; this.wrong = this.wrongT > .5;
    this.stuckT = Math.abs(this.v) < 2 && inp.throttle > 0 && !spinning ? this.stuckT + dt : 0;
    if (over > T.def.hard || this.outT > P.outSeconds || this.wrongT > P.outSeconds || this.stuckT > 2.5) this.respawn(race);
  }
  /* 높이: 길을 따라 오르내리다가, 길이 갑자기 꺼지면 날아오름 */
  rise(dt, race) {
    const P = C.PHYS, T = race.track, g = T.ground(this.s);
    if (!this.air) {
      const gv = (g - this.y) / dt;
      if (gv < this.vy - 6 && this.v > 12) { this.air = true; this.airT = 0; race.emit(this, 'jump'); }
      else { this.y = g; this.vy += (gv - this.vy) * .35; }
    }
    if (this.air) {
      this.vy -= P.gravity * dt; this.y += this.vy * dt; this.airT += dt;
      if (this.y <= g) { this.y = g; this.air = false; this.vy = 0; this.suspV -= Math.min(3, 1 + this.airT * 3); if (this.airT > .25) race.emit(this, 'land', this.airT); }
    }
    this.incline = T.slope(this.s) * Math.cos(this.h - T.hd[this.idx]);
  }
  endDrift(race, reward) {
    const st = this.stage, held = this.driftT, P = C.PHYS; this.drift = 0; this.afterDrift = .32;
    if (reward && st) {
      this.boost(st === 2 ? P.miniOrangeTime : P.miniBlueTime, 'mini');
      race.emit(this, 'mini');
    }
    if (reward && held >= P.instantHold) {
      this.instantReady = true; this.instantWinT = P.instantWin;
    }
    this.driftT = 0;
  }
};

/* ============ 카트 모양 (재질 구분: 차체 광택 · 유리 · 고무 타이어 · 금속) ============
   이 Three 묶음에는 표준(Standard/Physical) 재질이 없어, 같은 역할을 하는 작은 광택 셰이더를 직접 씀 */
let toon, ink = null, MAT = null, inkReady = false;
const mats = () => {
  if (!toon) {
    const g = new THREE.DataTexture(new Uint8Array([120, 190, 255]), 3, 1, THREE.RedFormat); g.minFilter = g.magFilter = THREE.NearestFilter; g.needsUpdate = true;
    toon = new THREE.MeshToonMaterial({ vertexColors: true, gradientMap: g });
  }
  if (!inkReady) { ink = new THREE.ShaderMaterial({ side: THREE.BackSide, vertexShader: 'void main(){gl_Position=projectionMatrix*modelViewMatrix*vec4(position+normal*.035,1.);}', fragmentShader: 'void main(){gl_FragColor=vec4(.06,.06,.14,1.);}' }); inkReady = true; }
};
const KUNI = {
  dir: { value: new THREE.Vector3(.5, .7, .5).normalize() }, sun: { value: new THREE.Vector3(1, 1, 1) }, amb: { value: new THREE.Vector3(.6, .6, .64) },
  spec: { value: new THREE.Vector3(1, .98, .95) }, fogC: { value: new THREE.Vector3(.75, .88, 1) }, fogN: { value: 150 }, fogF: { value: 800 },
};
const kartVS = 'attribute vec3 color;varying vec3 vN;varying vec3 vC;varying vec3 vW;void main(){vC=color;vN=normalize(mat3(modelMatrix)*normal);vec4 wp=modelMatrix*vec4(position,1.);vW=wp.xyz;gl_Position=projectionMatrix*viewMatrix*wp;}';
const kartFS = `uniform vec3 uDir,uSun,uAmb,uSpecC,uFogC;uniform float uShin,uSpec,uOp,uFogN,uFogF;varying vec3 vN;varying vec3 vC;varying vec3 vW;
void main(){vec3 N=normalize(vN);if(!gl_FrontFacing)N=-N;vec3 L=normalize(uDir);vec3 V=normalize(cameraPosition-vW);float d=max(dot(N,L),0.);vec3 H=normalize(L+V);float s=pow(max(dot(N,H),0.),uShin)*uSpec;
  vec3 col=vC*(uAmb+uSun*d)+uSpecC*s;float f=smoothstep(uFogN,uFogF,length(cameraPosition-vW));col=mix(col,uFogC,f);gl_FragColor=vec4(col,uOp);
  #include <colorspace_fragment>
}`;
const glossy = (spec, shin, op) => {
  const o = { uniforms: { uDir: KUNI.dir, uSun: KUNI.sun, uAmb: KUNI.amb, uSpecC: KUNI.spec, uFogC: KUNI.fogC, uFogN: KUNI.fogN, uFogF: KUNI.fogF, uShin: { value: shin }, uSpec: { value: spec }, uOp: { value: op } }, vertexShader: kartVS, fragmentShader: kartFS, transparent: op < 1, depthWrite: op >= 1 };
  if (op < 1) o.side = THREE.DoubleSide;
  return new THREE.ShaderMaterial(o);
};
/* 트랙 하늘·빛에 맞춰 카트 재질의 빛을 맞춤 (track.js 의 world.light) */
SK.setKartLight = L => { if (!L) return; KUNI.dir.value.set(L.dir[0], L.dir[1], L.dir[2]).normalize(); KUNI.sun.value.set(L.sun[0], L.sun[1], L.sun[2]); KUNI.amb.value.set(L.amb[0], L.amb[1], L.amb[2]); KUNI.spec.value.set(L.spec[0], L.spec[1], L.spec[2]); KUNI.fogC.value.set(L.fog[0], L.fog[1], L.fog[2]); KUNI.fogN.value = L.fogN; KUNI.fogF.value = L.fogF; };
const getMats = () => {
  if (MAT) return MAT; mats();
  MAT = {
    body: glossy(.62, 46, 1),      // 차체: 광택·금속 느낌
    metal: glossy(1.15, 72, 1),    // 배기구·롤바·휠허브: 반짝이는 금속
    rubber: glossy(.04, 5, 1),     // 타이어: 무광 고무
    glass: glossy(1.6, 96, .46),   // 바이저: 반투명 유리
  };
  return MAT;
};
const SHARED = () => new Set([toon, ink, ...Object.values(getMats())]);
const shade = (hex, k) => { const c = new THREE.Color(hex); return k < 1 ? c.multiplyScalar(k) : c.lerp(new THREE.Color(0xffffff), k - 1); };

function headParts(id) {
  const P = SK.part, S = (r, a = 16, b = 12) => new THREE.SphereGeometry(r, a, b), out = [];
  const eyes = (z, y = .02, gap = .2, c = 0x1b1b2e) => { for (const s of [-1, 1]) out.push(P(S(.085, 8, 6), c, s * gap, y, z, 0, 0, 0, 1, 1.35, .6), P(S(.028, 6, 4), 0xffffff, s * gap + .03, y + .05, z + .045), P(S(.07, 6, 4), 0xff9aa2, s * (gap + .15), y - .13, z - .06, 0, 0, 0, 1, .6, .5)); };
  if (id === 'sprout') {
    out.push(P(S(.56), 0xffe3c2), P(new THREE.SphereGeometry(.6, 18, 9, 0, 6.3, 0, 1.55), 0x4cc26a, 0, .04, -.05, -.18), P(new THREE.CylinderGeometry(.045, .055, .35, 6), 0x2e8b4a, 0, .75, -.05));
    for (const s of [-1, 1]) out.push(P(S(.2, 10, 8), 0x8be36a, s * .2, .98, -.05, 0, 0, s * .5, 1.2, .35, .75)); eyes(.5);
  } else if (id === 'tofu') {
    out.push(P(new THREE.RoundedBoxGeometry(1, .92, .92, 3, .16), 0xfffaf0), P(new THREE.TorusGeometry(.6, .07, 6, 20, Math.PI), 0xff6b5a, 0, .06, 0));
    for (const s of [-1, 1]) out.push(P(new THREE.CylinderGeometry(.23, .23, .2, 14), 0xff6b5a, s * .58, 0, 0, 0, 0, Math.PI / 2)); eyes(.46);
  } else if (id === 'cat') {
    out.push(P(S(.57), 0xffa947), P(S(.24), 0xfff3e0, 0, -.17, .42, 0, 0, 0, 1.15, .75, .7), P(S(.055, 6, 5), 0xff6f91, 0, -.08, .59));
    for (const s of [-1, 1]) out.push(P(new THREE.ConeGeometry(.2, .36, 4), 0xffa947, s * .33, .56, 0, 0, .78, -s * .3), P(new THREE.ConeGeometry(.1, .2, 4), 0xffc9d2, s * .33, .55, .09, 0, .78, -s * .3), P(new THREE.BoxGeometry(.09, .3, .05), 0xd97a1c, s * .14, .5, -.28, -.6)); eyes(.5, .05, .23);
  } else {
    out.push(P(S(.54), 0xffdcc0), P(new THREE.SphereGeometry(.6, 18, 10, 0, 6.3, 0, 1.75), 0x7a4dff, 0, .03, -.06, -.3), P(new THREE.CylinderGeometry(.03, .03, .4, 5), 0xffffff, 0, .78, -.1), P(new THREE.OctahedronGeometry(.17), 0xffd23f, 0, 1.08, -.1, 0, 0, 0, 1, 1.15, .7), P(new THREE.TorusGeometry(.17, .045, 6, 14), 0xffd23f, -.18, .37, .4, -.55), P(new THREE.TorusGeometry(.17, .045, 6, 14), 0xffd23f, .18, .37, .4, -.55)); eyes(.48, -.02);
  }
  return out;
}

/* 캐릭터별 스포일러 장식 (실루엣 개성) */
function charKit(id, color) {
  const P = SK.part, out = [], c = shade(color, 1.3);
  if (id === 'sprout') { for (const s of [-1, 1]) out.push(P(new THREE.SphereGeometry(.26, 8, 6), 0x8be36a, s * .62, 1.95, -1.55, 0, 0, s * .5, 1.3, .38, .8), P(new THREE.CylinderGeometry(.04, .05, .26, 5), 0x2e8b4a, s * .62, 1.78, -1.55)); }
  else if (id === 'tofu') { for (const s of [-1, 1]) out.push(P(new THREE.CylinderGeometry(.2, .2, .14, 14), 0xfff6e8, s * .72, 1.86, -1.5, 0, 0, Math.PI / 2), P(new THREE.CylinderGeometry(.11, .11, .17, 12), 0xff6b5a, s * .72, 1.86, -1.5, 0, 0, Math.PI / 2)); }
  else if (id === 'cat') { out.push(P(new THREE.CapsuleGeometry(.1, .8, 3, 6), 0xffa947, .55, 1.8, -1.6, .5, 0, -.5), P(new THREE.ConeGeometry(.16, .3, 4), 0xffa947, -.9, 1.78, -1.55, 0, .4, .5), P(new THREE.ConeGeometry(.16, .3, 4), 0xffa947, .9, 1.78, -1.55, 0, -.4, -.5)); }
  else { out.push(P(new THREE.OctahedronGeometry(.24), 0xffd23f, 0, 2.0, -1.5, 0, 0, 0, 1, 1.2, .6), P(new THREE.BoxGeometry(.1, .5, .5), c, -.92, 1.84, -1.48, -.12, 0, .5), P(new THREE.BoxGeometry(.1, .5, .5), c, .92, 1.84, -1.48, -.12, 0, -.5)); }
  return out;
}

SK.makeKartMesh = (color, char, nameTag) => {
  const MT = getMats(), P = SK.part, root = new THREE.Group(); root.rotation.order = 'YXZ'; const body = new THREE.Group(); root.add(body);
  const dark = 0x2a2d3e, metal = 0xd5dbe6, hi = shade(color, 1.35), lo = shade(color, .72), S = (r, a = 16, b = 12) => new THREE.SphereGeometry(r, a, b);
  /* 차체(광택 금속) 파츠 */
  const bp = [
    P(new THREE.RoundedBoxGeometry(1.7, .42, 2.7, 3, .18), color, 0, .5, 0),
    P(S(.8), color, 0, .56, .95, 0, 0, 0, 1.02, .44, .95), P(new THREE.BoxGeometry(.3, .05, 1.1), 0xffffff, 0, .89, .98, .17),
    P(new THREE.RoundedBoxGeometry(1.35, .4, .5, 2, .15), hi, 0, .8, .35), P(new THREE.CapsuleGeometry(.17, 1.45, 4, 8), metal, 0, .42, 1.72, 0, 0, Math.PI / 2),
    P(new THREE.RoundedBoxGeometry(1.1, .95, .32, 3, .14), dark, 0, 1.02, -.62, -.16), P(new THREE.RoundedBoxGeometry(1.25, .5, .7, 2, .14), lo, 0, .82, -1.12),
    P(new THREE.TorusGeometry(.25, .055, 6, 16), dark, 0, 1.12, .42, -.6), P(new THREE.CylinderGeometry(.04, .04, .5, 5), dark, 0, .96, .6, 1),
    P(new THREE.RoundedBoxGeometry(2.05, .12, .52, 2, .05), color, 0, 1.62, -1.5, -.12), P(new THREE.BoxGeometry(2.06, .1, .12), 0xffffff, 0, 1.68, -1.28, -.12),
    ...charKit(char, color),
  ];
  /* 금속(배기구·롤바·휠허브) 파츠 */
  const mp = [];
  /* 고무 타이어와 스포크 */
  for (const s of [-1, 1]) {
    bp.push(P(new THREE.CapsuleGeometry(.26, 1.15, 4, 10), hi, s * .98, .5, -.02, Math.PI / 2), P(new THREE.BoxGeometry(.09, .8, .3), dark, s * .62, 1.25, -1.45, -.15));
    mp.push(P(new THREE.CylinderGeometry(.17, .13, .55, 10), metal, s * .38, .72, -1.62, -Math.PI / 2 + .2), P(new THREE.CylinderGeometry(.12, .12, .02, 10), 0x15151f, s * .38, .775, -1.9, -Math.PI / 2 + .2));
    bp.push(P(S(.15, 10, 8), 0xfff6cf, s * .5, .68, 1.6, 0, 0, 0, 1, 1, .6), P(new THREE.BoxGeometry(.3, .14, .06), 0xff3b30, s * .72, .6, -1.36));
  }
  mp.push(P(new THREE.CylinderGeometry(.05, .05, 1.7, 6), metal, 0, 1.28, .92, 1.1), P(new THREE.CylinderGeometry(.05, .05, 1.7, 6), metal, 0, 1.28, .92, 1.1, 0, .25));
  /* 유리(바이저) 파츠 */
  const gp = [P(new THREE.SphereGeometry(.6, 16, 9, 0, 6.3, 0, 1.35), 0x9fe8ff, 0, 1.28, .34, -.35, 0, 0, 1.05, .78, .62), P(new THREE.BoxGeometry(.26, .2, .05), 0x9fe8ff, 0, 1.02, .96, .2)];

  const mk = (parts, mat, parent, line) => { if (!parts.length) return null; const g = SK.merge(parts), m = new THREE.Mesh(g, mat); m.castShadow = mat !== MT.glass; parent.add(m); if (line) { const o = new THREE.Mesh(g, ink); parent.add(o); } return m; };
  mk(bp, MT.body, body, true); mk(mp, MT.metal, body, false); mk(gp, MT.glass, body, false);
  const driver = new THREE.Group(); driver.position.set(0, 1.05, -.18); body.add(driver);
  mk([P(new THREE.CapsuleGeometry(.33, .3, 4, 10), lo, 0, .1, 0), P(new THREE.CapsuleGeometry(.1, .42, 3, 6), lo, .36, .16, .3, 1.15, 0, -.25), P(new THREE.CapsuleGeometry(.1, .42, 3, 6), lo, -.36, .16, .3, 1.15, 0, .25), P(S(.12, 8, 6), 0xffffff, .24, .08, .56), P(S(.12, 8, 6), 0xffffff, -.24, .08, .56)], toon, driver, true);
  const head = new THREE.Group(); head.position.set(0, .92, .02); driver.add(head); mk(headParts(char), toon, head, true);
  const wheels = [], tireG = SK.merge([P(new THREE.CylinderGeometry(.43, .43, .4, 18), 0x22242e, 0, 0, 0, 0, 0, Math.PI / 2), ...[0, 1, 2, 3, 4].map(i => P(new THREE.CylinderGeometry(.05, .05, .44, 6), 0x22242e, 0, Math.cos(i * 1.2566) * .18, Math.sin(i * 1.2566) * .18, 0, 0, Math.PI / 2))]);
  const hubG = SK.merge([P(new THREE.CylinderGeometry(.25, .25, .42, 12), 0xf4f6fb, 0, 0, 0, 0, 0, Math.PI / 2), P(new THREE.CylinderGeometry(.11, .11, .46, 10), color, 0, 0, 0, 0, 0, Math.PI / 2)]);
  for (const [x, z] of [[1, 1.02], [-1, 1.02], [1.04, -1.05], [-1.04, -1.05]]) {
    const p = new THREE.Group(); p.position.set(x, .43, z); const sp = new THREE.Group(); p.add(sp);
    const t = new THREE.Mesh(tireG, MT.rubber); t.castShadow = true; sp.add(t); const h = new THREE.Mesh(hubG, MT.metal); sp.add(h);
    root.add(p); wheels.push({ p, sp });
  }

  /* 부스터 불꽃 */
  const flames = [], fm = (c, o) => new THREE.MeshBasicMaterial({ color: c, transparent: true, opacity: o, blending: THREE.AdditiveBlending, depthWrite: false, fog: false });
  const cone = new THREE.ConeGeometry(.3, 1.9, 10, 1, true); cone.rotateX(-Math.PI / 2); cone.translate(0, 0, -.95);
  for (const s of [-1, 1]) { const f = new THREE.Group(); f.position.set(s * .38, .77, -1.85); const a = new THREE.Mesh(cone, fm(0x2f9bff, .75)), b = new THREE.Mesh(cone, fm(0xfff0b0, .95)); b.scale.set(.5, .5, .6); f.add(a, b); f.visible = false; body.add(f); flames.push({ f, a }); }
  /* 드리프트 단계별 불꽃 (뒷바퀴 옆) */
  const dfCone = new THREE.ConeGeometry(.16, 1.0, 8, 1, true); dfCone.rotateX(-Math.PI / 2); dfCone.translate(0, 0, -.5);
  const dfMat = fm(0x9fb4c8, .8), driftFlames = [];
  for (const s of [-1, 1]) { const f = new THREE.Mesh(dfCone, dfMat); f.position.set(s * 1.04, .5, -1.25); f.visible = false; body.add(f); driftFlames.push(f); }
  /* 실드·그림자·비행접시 */
  const shield = new THREE.Mesh(new THREE.IcosahedronGeometry(2.25, 2), new THREE.MeshBasicMaterial({ color: 0x59f0ff, transparent: true, opacity: .26, depthWrite: false, blending: THREE.AdditiveBlending })); shield.position.y = 1; shield.visible = false; root.add(shield);
  const bg = new THREE.CircleGeometry(1.7, 20); bg.rotateX(-Math.PI / 2); const blob = new THREE.Mesh(bg, new THREE.MeshBasicMaterial({ color: 0, transparent: true, opacity: .26, depthWrite: false })); blob.position.y = .07; blob.scale.z = 1.25; root.add(blob);
  const ufo = SK.makeUfo(); ufo.position.y = 4.4; ufo.visible = false; root.add(ufo);
  let tag = null; if (nameTag) { const t = SK.canvasTex(256, 64, (c, w, h) => { c.font = '38px "BHS", sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.lineWidth = 9; c.strokeStyle = '#14264d'; c.lineJoin = 'round'; c.strokeText(nameTag, w / 2, h / 2); c.fillStyle = '#fff'; c.fillText(nameTag, w / 2, h / 2); }); tag = new THREE.Mesh(new THREE.PlaneGeometry(3.2, .8), new THREE.MeshBasicMaterial({ map: t, transparent: true, depthWrite: false, fog: false })); tag.position.y = 3.5; root.add(tag); }

  let roll = 0, t = 0;
  root.userData.update = (k, dt, a, cam) => {
    t += dt; root.position.set(U.lerp(k.px, k.x, a), U.lerp(k.py, k.y, a), U.lerp(k.pz, k.z, a));
    let yaw = k.ph + U.ang(k.h - k.ph) * a, hop = 0;
    if (k.spin > 0) { const q = 1 - k.spin / k.spinMax; yaw += q * Math.PI * (k.spinKind === 'spin' ? 6 : 4); if (k.spinKind !== 'spin') hop = Math.sin(Math.min(1, q * 1.5) * Math.PI) * 2.4; }
    /* 쇼룸 반응: 캐릭터·색을 고르면 폴짝 점프 + 기울기 */
    let kick = 0; if (k.kick > 0) { const q = 1 - k.kick / .55; kick = Math.sin(q * Math.PI); hop += kick * 1.0; }
    const lean = k.air ? -Math.atan2(k.vy, Math.max(12, k.v)) * .7 : -Math.atan(k.incline || 0);
    root.rotation.y = yaw; root.rotation.x += (lean - root.rotation.x) * Math.min(1, dt * (k.air ? 5 : 14)); blob.visible = !k.air; roll += k.v * dt / .43;
    // 스프링-댐퍼 서스펜션 (k=120, c=14)
    const suspF = -120 * (k.suspY || 0) - 14 * (k.suspV || 0);
    k.suspV = (k.suspV || 0) + suspF * dt; k.suspY = U.clamp((k.suspY || 0) + k.suspV * dt, -0.18, 0.22);
    const sp = U.clamp(Math.abs(k.v) / 50, 0, 1.3), shake = k.off ? .06 : .01;
    const hopY = k.hopY || 0;
    /* 편한 운전 모드(내 카트): 차체 상하 떨림을 끔 */
    const ez = !!(SK.game && SK.game.opt && SK.game.opt.easy && k.isPlayer);
    body.position.y = hop + hopY + k.suspY * (ez ? .5 : 1) + (ez ? 0 : Math.sin(t * 43) * shake * sp);
    // 롤(±0.12rad) & 피치(±0.07rad) + 쇼룸 반응 기울기
    const targetRoll = (k.drift ? -k.drift * 0.2 : k.steer * 0.14 * sp) + Math.sin((1 - Math.max(0, k.kick || 0) / .55) * Math.PI * 2) * .2 * ((k.kick || 0) > 0 ? 1 : 0);
    body.rotation.z += (targetRoll - body.rotation.z) * Math.min(1, dt * 10);
    const targetPitch = k.boostT > 0 ? -0.07 : (k.brake ? 0.065 : (k.v > 5 ? -0.025 * sp : 0));
    body.rotation.x += (targetPitch - body.rotation.x) * Math.min(1, dt * 9);
    /* 0.1.8 입체감: 운전자도 몸을 같이 기울이고, 고개를 꺾는 쪽으로 돌리고 숙임 */
    const aim = U.clamp(k.steer + k.slip * .6, -1, 1);
    driver.rotation.z = body.rotation.z * -0.25;
    head.rotation.y += (-aim * .62 - head.rotation.y) * Math.min(1, dt * 12);
    head.rotation.x += ((k.drift ? .1 : 0) + (k.boostT > 0 ? -.12 : 0) - head.rotation.x) * Math.min(1, dt * 8);
    head.position.y = .92 + Math.sin(t * 6) * .012 * sp;
    wheels.forEach((w, i) => { w.sp.rotation.x = roll; w.p.position.y = .43 + hop + hopY * .65; if (i < 2) w.p.rotation.y = -k.steer * .42 - k.slip * .8; });
    const on = k.boostT > 0, big = k.boostKind === 'mini' ? .78 : k.boostKind === 'instant' ? 1.05 : 1.38;
    const fCol = k.boostKind === 'mini' ? 0xff8a2a : k.boostKind === 'instant' ? 0xffd23f : k.boostKind === 'pad' ? 0x35f0ff : 0x2f9bff;
    for (const { f, a: m } of flames) { f.visible = on; if (on) { const q = big * (.8 + Math.random() * .4); f.scale.set(big, big, q * 1.25); m.material.color.setHex(fCol); } }
    /* 드리프트 단계 불꽃: 0단계 회백 → 1단계 파랑 → 2단계 주황 */
    const dOn = !!k.drift && !k.air && Math.abs(k.v) > 8, st = k.stage || 0;
    if (dOn) { const sz = st === 2 ? 1.45 : st === 1 ? .95 : .5; dfMat.color.setHex(st === 2 ? 0xff8a1f : st === 1 ? 0x39b6ff : 0xa8c4dd); dfMat.opacity = st === 2 ? .95 : .75; for (const f of driftFlames) { f.visible = true; const q = sz * (.8 + Math.random() * .45); f.scale.set(st === 2 ? 1.5 : 1, st === 2 ? 1.5 : 1, q * 1.3); } }
    else for (const f of driftFlames) f.visible = false;
    shield.visible = k.shield > 0; if (shield.visible) { shield.rotation.y = t * 2; shield.material.opacity = k.shield < 1.2 && Math.sin(t * 25) > 0 ? .08 : .26; }
    ufo.visible = k.slow > 0; if (ufo.visible) { ufo.rotation.y = t * 4; ufo.position.y = 4.4 + Math.sin(t * 6) * .2; }
    body.visible = !(k.safe > 0 && k.spin <= 0 && Math.sin(t * 38) > .3); for (const w of wheels) w.p.visible = body.visible;
    if (tag) tag.quaternion.copy(root.quaternion).invert().multiply(cam.quaternion);
  };
  root.userData.tag = tag;
  root.userData.dispose = () => { const sh = SHARED(); root.traverse(o => { if (o.geometry) o.geometry.dispose(); if (o.material && !sh.has(o.material)) { if (o.material.map) o.material.map.dispose(); o.material.dispose(); } }); };
  return root;
};
/* 최고 기록 고스트 카트: 반투명 */
SK.makeGhostMesh = (color, char) => {
  const m = SK.makeKartMesh(color, char);
  const gm = new THREE.MeshBasicMaterial({ color: 0xbfe9ff, transparent: true, opacity: .34, depthWrite: false, fog: false });
  const sh = SHARED(), old = new Set();
  m.traverse(o => { if (o.isMesh) { if (o.material === ink) { o.visible = false; return; } if (o.material && !sh.has(o.material) && o.material !== gm) old.add(o.material); o.material = gm; o.castShadow = false; } });
  old.forEach(x => { if (x.map) x.map.dispose(); x.dispose(); });   // 고스트용으로 바꿔 단 카트 전용 재질도 정리
  m.userData.ghostMat = gm; m.userData.dispose = () => { m.traverse(o => { if (o.geometry) o.geometry.dispose(); }); gm.dispose(); };
  m.userData.update = () => { };
  return m;
};
SK.makeUfo = () => {
  mats(); const P = SK.part, g = new THREE.Group(), parts = [P(new THREE.SphereGeometry(1.5, 18, 10), 0xb7a4ff, 0, 0, 0, 0, 0, 0, 1, .28, 1), P(new THREE.SphereGeometry(.65, 14, 8), 0x8ff5ff, 0, .3, 0)];
  for (let i = 0; i < 6; i++) parts.push(P(new THREE.SphereGeometry(.16, 6, 5), i & 1 ? 0xffd23f : 0xff5fae, Math.cos(i * 1.047) * 1.2, -.12, Math.sin(i * 1.047) * 1.2));
  const beam = new THREE.Mesh(new THREE.ConeGeometry(1.7, 4, 16, 1, true), new THREE.MeshBasicMaterial({ color: 0xa6ff7a, transparent: true, opacity: .28, depthWrite: false, side: THREE.DoubleSide, blending: THREE.AdditiveBlending })); beam.position.y = -2.1;
  g.add(new THREE.Mesh(SK.merge(parts), toon), beam); return g;
};
SK.toon = () => { mats(); return toon; };
})();

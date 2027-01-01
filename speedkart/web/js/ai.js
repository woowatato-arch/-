/* 경쟁 카트의 운전: 사람과 똑같은 주행 계산을 쓰고, 조작만 대신함 (0.1.6 - 노면·좁은 다리·간헐천 대응) */
(() => {
const U = SK.U, C = SK.CFG;
SK.Driver = class {
  constructor(level, seed) { this.L = C.AI[level]; this.r = U.rng(seed || 1); this.lane = (this.r() - .5) * 8; this.laneTo = this.lane; this.laneT = 0; this.nitroT = U.range(this.r(), this.L.nitroDelay); this.itemT = 2; this.inp = { steer: 0, throttle: 1, brake: 0, drift: false }; this.willDrift = true; this.corner = false; this.tmp = {}; }
  think(k, race, dt) {
    const T = race.track, P = C.PHYS, L = this.L, inp = this.inp, v = Math.max(8, k.v), sf = SK.surfInfo(T.surfAt(k.s, k.lat));
    const G = U.clamp(sf.grip, .5, 1.1);                        // 노면 그립 (빙판 0.6 → 미끄럼 주의)
    /* 앞쪽 좁은 다리 폭에 맞춰 달릴 수 있는 폭 제한 */
    const nzAhead = T.narrowAt ? T.narrowAt(k.s + Math.max(10, v * .5)) : null;
    const laneMax = nzAhead ? nzAhead.w * .5 : T.half * .52;
    /* 달릴 줄 고르기 */
    this.laneT -= dt; if (this.laneT <= 0) { this.laneT = 1.5 + this.r() * 3; this.laneTo = (this.r() - .5) * T.half * 1.1 * (sf.speed < .85 ? .5 : 1); }
    let ahead = 0; for (let d = v * .3; d < v * 1.1; d += 5) ahead += T.curv(k.s + d); ahead /= Math.ceil(v * .8 / 5);
    let want = this.laneTo, cornerShift = Math.min(laneMax, T.half * .42); if (Math.abs(ahead) > .006) want = -Math.sign(ahead) * cornerShift + this.laneTo * .25; // 코너 안쪽으로
    if (T.pads && k.padCd <= 0) for (const pd of T.pads) { const ds = T.wrap(pd.s - k.s); if (ds > 4 && ds < 42 && Math.abs(pd.lat - want) < 5.5 && Math.abs(pd.lat) < laneMax) { want = pd.lat; break; } }
    /* 용암 간헐천: 경고·분출 중이면 옆으로 비킴 */
    if (T.geysers && T.geysers.length) for (const gs of T.geysers) {
      const ds = T.wrap(gs.s - k.s); if (ds > v * .7 + 10 || ds < 1) continue;
      const st = T.geyserState(gs, race.time); if (st.st === 0) continue;
      if (Math.abs(gs.lat - this.lane) < 4.2) { want = U.clamp(gs.lat > 0 ? gs.lat - 5.4 : gs.lat + 5.4, -laneMax, laneMax); break; }
    }
    if (race.items) want = race.items.advise(k, want, this);
    want = U.clamp(want, -laneMax, laneMax);
    this.lane += U.clamp(want - this.lane, -7 * dt, 7 * dt);
    this.lane = U.clamp(this.lane, -laneMax, laneMax);
    const p = T.at(k.s + 9 + v * .36, this.lane, this.tmp), err = U.ang(Math.atan2(p.x - k.x, p.z - k.z) - k.m); // +면 왼쪽으로 가야 함
    /* 빙판에서는 핸들이 둔해 덜 꺾고, 모래·용암에서는 흔들림을 줄여 곧게 */
    const gain = 3.4 * (G < .8 ? .82 : 1), wob = .05 * L.wobble * (sf.speed < .85 ? .3 : G < .8 ? .5 : 1);
    let steer = U.clamp(-err * gain, -1, 1) + Math.sin(race.time * 1.7 + this.lane) * wob;

    /* 드리프트 판단: 빙판은 조금 일찍, 모래·용암은 조금 늦게 */
    const near = T.curv(k.s + v * .42), need = Math.abs(near) * v;
    const driftAt = .62 * (G < .75 ? .82 : 1) * (sf.speed < .85 ? 1.18 : 1);
    if (need > driftAt && !this.corner) { this.corner = true; this.willDrift = this.r() < L.drift; } else if (need < .35) this.corner = false;
    if (!k.drift) { inp.drift = this.willDrift && need > driftAt && Math.abs(err) > .05 && Math.sign(near) === Math.sign(err) && k.v > P.driftMinKmh / 3.6 * (G < .7 ? .85 : 1); if (inp.drift) steer = -Math.sign(near); }
    else { const goal = -err * k.drift; inp.drift = goal > -.16 && !(need < .3 && goal < .06); steer = U.clamp(goal * (G < .75 ? 4 : 5) - .35, -1, 1) * k.drift; }
    inp.steer = steer;
    const sharp = Math.abs(err) > .5 && k.v > 26; inp.throttle = sharp ? 0 : 1; inp.brake = Math.abs(err) > .8 && k.v > 24 ? 1 : 0;

    /* 앞뒤 차이에 따라 아주 조금만 속도 보정 */
    const me = race.player; let mul = L.speed;
    if (k !== me && !me.finish) mul += U.clamp((me.dist - k.dist) / 90, -1, 1) * L.rubber;
    if (!k.isPlayer) k.speedMul = mul;

    /* 부스터와 아이템 */
    if (race.mode === 'infinite') {
      /* 무한 부스터: 게이지가 차는 대로 바로 사용 */
      if (k.nitro > 0 && k.boostT <= 0 && !k.drift && k.spin <= 0) race.useNitro(k);
    } else if (k.nitro > 0) {
      this.nitroT -= dt; if (this.nitroT <= 0 && Math.abs(ahead) < .006 && !k.drift && k.boostT <= 0) { race.useNitro(k); this.nitroT = U.range(this.r(), L.nitroDelay); }
    }
    if (k.items.length && race.items) { this.itemT -= dt; if (this.itemT <= 0 && race.items.aiReady(k, ahead)) { race.items.use(k); this.itemT = U.range(this.r(), L.itemDelay); } }
    return inp;
  }
};
})();

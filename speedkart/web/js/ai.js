/* 경쟁 카트의 운전: 사람과 똑같은 주행 계산을 쓰고, 조작만 대신함 */
(() => {
const U = SK.U, C = SK.CFG;
SK.Driver = class {
  constructor(level, seed) { this.L = C.AI[level]; this.r = U.rng(seed || 1); this.lane = (this.r() - .5) * 8; this.laneTo = this.lane; this.laneT = 0; this.nitroT = U.range(this.r(), this.L.nitroDelay); this.itemT = 2; this.inp = { steer: 0, throttle: 1, brake: 0, drift: false }; this.willDrift = true; this.corner = false; this.tmp = {}; }
  think(k, race, dt) {
    const T = race.track, P = C.PHYS, L = this.L, inp = this.inp, v = Math.max(8, k.v);
    /* 달릴 줄 고르기 */
    this.laneT -= dt; if (this.laneT <= 0) { this.laneT = 1.5 + this.r() * 3; this.laneTo = (this.r() - .5) * T.half * 1.1; }
    let ahead = 0; for (let d = v * .3; d < v * 1.1; d += 5) ahead += T.curv(k.s + d); ahead /= Math.ceil(v * .8 / 5);
    let want = this.laneTo; if (Math.abs(ahead) > .006) want = -Math.sign(ahead) * T.half * .42 + this.laneTo * .25; // 코너 안쪽으로
    if (T.pads && k.padCd <= 0) for (const pd of T.pads) { const ds = T.wrap(pd.s - k.s); if (ds > 4 && ds < 42 && Math.abs(pd.lat - want) < 5.5) { want = pd.lat; break; } }
    if (race.items) want = race.items.advise(k, want, this);
    this.lane += U.clamp(want - this.lane, -7 * dt, 7 * dt);
    const p = T.at(k.s + 9 + v * .36, this.lane, this.tmp), err = U.ang(Math.atan2(p.x - k.x, p.z - k.z) - k.m); // +면 왼쪽으로 가야 함
    let steer = U.clamp(-err * 3.4, -1, 1) + Math.sin(race.time * 1.7 + this.lane) * .05 * L.wobble;

    /* 드리프트 판단 */
    const near = T.curv(k.s + v * .42), need = Math.abs(near) * v;
    if (need > .62 && !this.corner) { this.corner = true; this.willDrift = this.r() < L.drift; } else if (need < .35) this.corner = false;
    if (!k.drift) { inp.drift = this.willDrift && need > .62 && Math.abs(err) > .05 && Math.sign(near) === Math.sign(err) && k.v > P.driftMinKmh / 3.6; if (inp.drift) steer = -Math.sign(near); }
    else { const goal = -err * k.drift; inp.drift = goal > -.16 && !(need < .3 && goal < .06); steer = U.clamp(goal * 5 - .35, -1, 1) * k.drift; }
    inp.steer = steer;
    const sharp = Math.abs(err) > .5 && k.v > 26; inp.throttle = sharp ? 0 : 1; inp.brake = Math.abs(err) > .8 && k.v > 24 ? 1 : 0;

    /* 앞뒤 차이에 따라 아주 조금만 속도 보정 */
    const me = race.player; let mul = L.speed;
    if (k !== me && !me.finish) mul += U.clamp((me.dist - k.dist) / 90, -1, 1) * L.rubber;
    if (!k.isPlayer) k.speedMul = mul;

    /* 부스터와 아이템 */
    if (k.nitro > 0) { this.nitroT -= dt; if (this.nitroT <= 0 && Math.abs(ahead) < .006 && !k.drift && k.boostT <= 0) { race.useNitro(k); this.nitroT = U.range(this.r(), L.nitroDelay); } }
    if (k.items.length && race.items) { this.itemT -= dt; if (this.itemT <= 0 && race.items.aiReady(k, ahead)) { race.items.use(k); this.itemT = U.range(this.r(), L.itemDelay); } }
    return inp;
  }
};
})();

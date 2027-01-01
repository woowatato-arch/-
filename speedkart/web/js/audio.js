/* 소리: 녹음 파일 없이 모두 즉석에서 만들어 냄 (효과음 + 트랙별 합성 BGM) */
(() => {
let A = null, out, bgmOut, noise, eng = null, skid = null, wind = null, bgmTimer = null, bgmStep = 0, bgmNight = false;
const au = SK.audio = {
  muted: false,
  bgmMuted: false,
  init() {
    if (A) { if (A.state !== 'running') A.resume(); return; }
    try {
      A = new (window.AudioContext || window.webkitAudioContext)();
      out = A.createGain(); out.gain.value = au.muted ? 0 : .8;
      bgmOut = A.createGain(); bgmOut.gain.value = (au.muted || au.bgmMuted) ? 0 : .22;
      const cp = A.createDynamicsCompressor();
      out.connect(cp); bgmOut.connect(cp); cp.connect(A.destination);
      noise = A.createBuffer(1, A.sampleRate, A.sampleRate); const d = noise.getChannelData(0); for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
      A.resume(); SK.log('소리 장치 준비됨 (' + A.sampleRate + ')');
    } catch (e) { A = null; SK.log('소리 장치를 열지 못함: ' + e.message); }
  },
  get state() { return A ? A.state : '아직 안 열림'; },
  mute(m) {
    au.muted = m;
    if (A) {
      out.gain.setTargetAtTime(m ? 0 : .8, A.currentTime, .03);
      bgmOut.gain.setTargetAtTime((m || au.bgmMuted) ? 0 : .22, A.currentTime, .05);
    }
  },
  muteBgm(m) {
    au.bgmMuted = m;
    if (A && bgmOut) bgmOut.gain.setTargetAtTime((au.muted || m) ? 0 : .22, A.currentTime, .05);
  },
  wake() { if (A && A.state !== 'running') A.resume(); },
  hold(p) { if (!A) return; if (p) A.suspend(); else A.resume(); },
  startBGM(night, theme) {
    if (!A) return;
    au.stopBGM();
    bgmNight = !!night;
    bgmStep = 0;
    const maple = theme === 'maple', bpm = night ? 138 : maple ? 140 : 132;
    const stepMs = (60 / bpm / 2) * 1000; // 8분음표
    const coastBass = [130.8, 130.8, 196, 130.8, 146.8, 146.8, 220, 146.8, 164.8, 164.8, 246.9, 164.8, 196, 174.6, 146.8, 130.8];
    const coastLead = [523.3, 0, 659.3, 784, 0, 659.3, 523.3, 0, 587.3, 0, 698.5, 880, 784, 0, 659.3, 587.3];
    const cityBass = [110, 110, 164.8, 110, 130.8, 130.8, 196, 130.8, 98, 98, 146.8, 98, 123.5, 110, 98, 82.4];
    const cityLead = [440, 523.3, 659.3, 0, 587.3, 523.3, 440, 392, 440, 0, 523.3, 659.3, 784, 659.3, 587.3, 523.3];
    /* 단풍 고갯길: 우리 가락 느낌의 다섯 음 선율 */
    const mapleBass = [146.8, 0, 220, 146.8, 0, 146.8, 220, 0, 130.8, 0, 196, 130.8, 0, 164.8, 220, 0], mapleLead = [587.3, 659.3, 880, 0, 784, 659.3, 587.3, 0, 523.3, 587.3, 659.3, 880, 784, 0, 659.3, 587.3];
    const tick = () => {
      if (!A || A.state !== 'running' || au.muted || au.bgmMuted) { bgmStep++; return; }
      const s = bgmStep++ % 16, now = A.currentTime;
      const bFreq = (maple ? mapleBass : bgmNight ? cityBass : coastBass)[s];
      const lFreq = (maple ? mapleLead : bgmNight ? cityLead : coastLead)[s];
      // 킥/비트
      if (s % 4 === 0) {
        const ko = A.createOscillator(), kg = A.createGain();
        ko.type = 'sine'; ko.frequency.setValueAtTime(bgmNight ? 135 : 120, now);
        ko.frequency.exponentialRampToValueAtTime(42, now + 0.11);
        kg.gain.setValueAtTime(0.32, now); kg.gain.exponentialRampToValueAtTime(0.001, now + 0.13);
        ko.connect(kg).connect(bgmOut); ko.start(now); ko.stop(now + 0.14);
      }
      // 베이스
      if (bFreq) {
        const bo = A.createOscillator(), bf = A.createBiquadFilter(), bg = A.createGain();
        bo.type = bgmNight ? 'sawtooth' : 'triangle'; bo.frequency.setValueAtTime(bFreq, now);
        bf.type = 'lowpass'; bf.frequency.value = bgmNight ? 620 : 500;
        bg.gain.setValueAtTime(0.18, now); bg.gain.exponentialRampToValueAtTime(0.001, now + 0.17);
        bo.connect(bf).connect(bg).connect(bgmOut); bo.start(now); bo.stop(now + 0.18);
      }
      // 멜로디
      if (lFreq) {
        const lo = A.createOscillator(), lg = A.createGain();
        lo.type = bgmNight ? 'square' : 'triangle'; lo.frequency.setValueAtTime(lFreq, now);
        lg.gain.setValueAtTime(bgmNight ? 0.055 : 0.09, now); lg.gain.exponentialRampToValueAtTime(0.001, now + 0.16);
        lo.connect(lg).connect(bgmOut); lo.start(now); lo.stop(now + 0.17);
      }
      // 하이햇
      if (s % 2 === 1 && noise) {
        const hn = A.createBufferSource(), hf = A.createBiquadFilter(), hg = A.createGain();
        hn.buffer = noise; hf.type = 'highpass'; hf.frequency.value = 6500;
        hg.gain.setValueAtTime(0.045, now); hg.gain.exponentialRampToValueAtTime(0.001, now + 0.04);
        hn.connect(hf).connect(hg).connect(bgmOut); hn.start(now); hn.stop(now + 0.05);
      }
    };
    bgmTimer = setInterval(tick, stepMs);
  },
  stopBGM() { if (bgmTimer) { clearInterval(bgmTimer); bgmTimer = null; } },
  startLoops() {
    if (!A || eng) return; const g = A.createGain(), f = A.createBiquadFilter(); g.gain.value = 0; f.type = 'lowpass'; f.frequency.value = 500; f.Q.value = 2;
    const o = [['sawtooth', 1, .5], ['square', .5, .4], ['sawtooth', 1.51, .16]].map(([t, m, v]) => { const x = A.createOscillator(), y = A.createGain(); x.type = t; y.gain.value = v; x.connect(y).connect(f); x.start(); return [x, m]; }); f.connect(g).connect(out); eng = { o, g, f };
    const loop = (freq, q) => { const s = A.createBufferSource(), b = A.createBiquadFilter(), v = A.createGain(); s.buffer = noise; s.loop = true; b.type = 'bandpass'; b.frequency.value = freq; b.Q.value = q; v.gain.value = 0; s.connect(b).connect(v).connect(out); s.start(); return { s, b, v }; }; skid = loop(1500, 5); wind = loop(700, .6);
  },
  stopLoops() { au.stopBGM(); if (!eng) return; eng.o.forEach(x => x[0].stop()); eng.g.disconnect(); for (const l of [skid, wind]) { l.s.stop(); l.v.disconnect(); } eng = null; },
  /* 매 화면마다: 엔진(가상 4단 변속)·슬립각 비례 스키드·바람 소리 조절 */
  drive(k, on) {
    if (!eng) return; const t = A.currentTime, r = Math.min(1.4, Math.abs(k.v) / 50), gear = (r * 4) % 1, hz = 48 + r * 78 + (r < 1 ? gear * 36 : 36) + (k.boostT > 0 ? 28 : 0);
    eng.o.forEach(([x, m]) => x.frequency.setTargetAtTime(hz * m, t, .05)); eng.f.frequency.setTargetAtTime(340 + r * 920 + (k.boostT > 0 ? 720 : 0), t, .08); eng.g.gain.setTargetAtTime(on ? .1 + r * .055 : 0, t, .08);
    const slipVol = Math.min(1, Math.abs(k.slip || 0) / 0.55);
    skid.v.gain.setTargetAtTime(on && (k.drift || k.spin > 0) ? (.07 + slipVol * .15) : 0, t, .05); skid.b.frequency.setTargetAtTime(1250 + r * 520 + Math.random() * 160, t, .04);
    wind.v.gain.setTargetAtTime(on ? r * r * .05 + (k.boostT > 0 ? .11 : 0) + (k.drafting ? .06 : 0) : 0, t, .14);
  },
  tone(f0, f1, t, v = .2, type = 'square', at = 0) { if (!A) return; const s = A.currentTime + at, o = A.createOscillator(), g = A.createGain(); o.type = type; o.frequency.setValueAtTime(f0, s); o.frequency.exponentialRampToValueAtTime(Math.max(20, f1), s + t); g.gain.setValueAtTime(0, s); g.gain.linearRampToValueAtTime(v, s + .008); g.gain.exponentialRampToValueAtTime(.001, s + t); o.connect(g).connect(out); o.start(s); o.stop(s + t + .02); },
  hiss(f0, f1, t, v = .3, q = 1, at = 0) { if (!A) return; const s = A.currentTime + at, n = A.createBufferSource(), b = A.createBiquadFilter(), g = A.createGain(); n.buffer = noise; n.loop = true; b.type = 'bandpass'; b.Q.value = q; b.frequency.setValueAtTime(f0, s); b.frequency.exponentialRampToValueAtTime(f1, s + t); g.gain.setValueAtTime(0, s); g.gain.linearRampToValueAtTime(v, s + .015); g.gain.exponentialRampToValueAtTime(.001, s + t); n.connect(b).connect(g).connect(out); n.start(s, Math.random()); n.stop(s + t + .02); },
  play(n) {
    if (!A) return; const T = au.tone, H = au.hiss, seq = (a, d, t, v, ty) => a.forEach((f, i) => T(f, f, t, v, ty, i * d));
    ({
      click: () => T(660, 880, .07, .12, 'triangle'), count: () => T(520, 520, .22, .22, 'square'), go: () => { T(1040, 1040, .55, .22, 'square'); T(1560, 1560, .5, .1, 'triangle'); },
      charge1: () => T(700, 1100, .12, .12, 'triangle'), charge2: () => { T(900, 1500, .14, .15, 'triangle'); T(1350, 2200, .14, .08, 'triangle', .05); },
      hop: () => T(210, 420, .09, .11, 'triangle'),
      startBoost: () => { T(180, 720, .4, .35, 'sawtooth'); H(500, 4600, .7, .42, .8); seq([523, 659, 784, 1047], .045, .2, .12, 'triangle'); },
      instant: () => { H(900, 4200, .38, .34, .9); T(360, 880, .24, .18, 'triangle'); },
      pad: () => { seq([587, 880, 1175], .04, .18, .16, 'triangle'); H(800, 3800, .5, .3, .8); },
      draft: () => { H(1200, 2800, .45, .14, 1.8); T(440, 660, .2, .06, 'sine'); },
      mini: () => { H(700, 3200, .35, .3, .8); T(240, 520, .25, .1, 'sawtooth'); }, boost: () => { T(130, 38, .5, .55, 'sine'); H(300, 4200, .9, .5, .7); H(3000, 900, 1.2, .16, .6, .25); T(180, 720, .6, .1, 'sawtooth'); },
      nitroReady: () => seq([784, 1175, 1568], .06, .14, .13, 'triangle'), got: () => seq([523, 659, 784, 1047, 1319], .05, .13, .13, 'square'), use: () => T(420, 840, .12, .14, 'triangle'), drop: () => T(500, 160, .22, .16, 'triangle'), launch: () => { H(500, 2600, .5, .35, 1); T(700, 200, .35, .14, 'sawtooth'); },
      shield: () => seq([600, 900, 1350], .05, .3, .1, 'sine'), block: () => { T(1500, 500, .3, .2, 'triangle'); H(4000, 1500, .2, .2, 2); }, slip: () => { T(1300, 260, .6, .18, 'sine'); H(1800, 900, .5, .16, 5); }, blast: () => { T(150, 28, .7, .7, 'sine'); H(900, 120, .8, .8, .5); }, slow: () => { for (let i = 0; i < 5; i++) T(900 - i * 90, 400, .16, .12, 'sine', i * .14); },
      jump: () => { T(260, 620, .26, .16, 'triangle'); H(900, 2600, .3, .16, 1); }, land: () => { T(150, 52, .18, .42, 'sine'); H(900, 300, .16, .22, .8); },
      warn: () => seq([1400, 1050, 1400, 1050], .11, .1, .13, 'square'), ufoWarn: () => seq([880, 990, 880, 990], .1, .14, .1, 'sine'), wall: () => { T(120, 45, .16, .45, 'sine'); H(1200, 400, .14, .3, .8); }, bumpk: () => T(170, 70, .12, .3, 'sine'), respawn: () => seq([392, 523, 659], .07, .16, .12, 'triangle'),
      lap: () => seq([784, 988, 1175], .08, .2, .14, 'square'), finalLap: () => seq([784, 784, 1175, 1568], .1, .2, .15, 'square'),
      win: () => { [[523, 0], [523, .14], [523, .28], [698, .42], [659, .72], [698, .87], [784, 1.02], [1047, 1.3]].forEach(([f, t], i) => { const d = i === 7 ? 1.2 : .26; T(f, f, d, .16, 'square', t); T(f * .75, f * .75, d, .09, 'square', t); T(f / 2, f / 2, d, .14, 'triangle', t); }); H(5000, 7000, 1.4, .08, .6, 1.3); }, done: () => seq([523, 659, 784, 659, 784], .14, .3, .14, 'square'),
    }[n] || (() => {}))();
  },
};
})();

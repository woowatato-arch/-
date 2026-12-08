/* 병음 도구: 음절 나누기, 성조, 한자와 맞추기 */
const P = (() => {
  const V = 'aeiouüāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ';
  const TONE = { 'ā':1,'á':2,'ǎ':3,'à':4,'ē':1,'é':2,'ě':3,'è':4,'ī':1,'í':2,'ǐ':3,'ì':4,'ō':1,'ó':2,'ǒ':3,'ò':4,'ū':1,'ú':2,'ǔ':3,'ù':4,'ǖ':1,'ǘ':2,'ǚ':3,'ǜ':4 };
  const PLAIN = { 'ā':'a','á':'a','ǎ':'a','à':'a','ē':'e','é':'e','ě':'e','è':'e','ī':'i','í':'i','ǐ':'i','ì':'i','ō':'o','ó':'o','ǒ':'o','ò':'o','ū':'u','ú':'u','ǔ':'u','ù':'u','ǖ':'ü','ǘ':'ü','ǚ':'ü','ǜ':'ü' };
  const isV = c => V.includes(c.toLowerCase());
  // 한 단어(공백 없는 덩어리)를 음절로 나눔
  function sylls(w) {
    const out = [];
    for (const part of w.split(/['’\-]/)) {
      if (!part) continue;
      const cl = []; // 모음 덩어리 [시작, 끝]
      for (let i = 0; i < part.length;) {
        if (isV(part[i])) { let j = i; while (j < part.length && isV(part[j])) j++; cl.push([i, j]); i = j; } else i++;
      }
      if (!cl.length) { out.push(part); continue; }
      let start = 0;
      for (let k = 0; k < cl.length; k++) {
        let end;
        if (k === cl.length - 1) end = part.length;
        else {
          const a = cl[k][1], b = cl[k + 1][0], C = part.slice(a, b).toLowerCase();
          let cut;
          if (C.length <= 1) cut = 0;
          else if (C.startsWith('ng') && C.length >= 3) cut = 2;
          else if (C[0] === 'n' || C[0] === 'r') cut = 1;
          else cut = 0;
          end = a + cut;
        }
        out.push(part.slice(start, end)); start = end;
      }
    }
    return out;
  }
  const tone = s => { for (const c of s) if (TONE[c.toLowerCase()]) return TONE[c.toLowerCase()]; return 0; };
  const plain = s => [...s.toLowerCase()].map(c => PLAIN[c] || c).join('').replace(/v/g, 'ü');
  const HZ = /[㐀-鿿]/;
  // 한자 문장과 병음을 맞춤: [{w:한자단어, p:병음단어, s:[음절...]}] 또는 null
  function align(z, p) {
    const chars = [...z].filter(c => HZ.test(c));
    const words = p.replace(/[，。！？、,.!?;；：:“”"()（）…—]/g, ' ').split(/\s+/).filter(Boolean);
    const res = []; let i = 0;
    for (const w of words) {
      const s0 = sylls(w), s = [];
      // 얼화(儿): 'diǎnr' → 'diǎn' + 'r' (한자 儿 하나에 대응)
      for (const x of s0) {
        const k = i + s.length;
        if (x.length > 1 && /r$/i.test(x) && plain(x) !== 'er' && chars[k + 1] === '儿') s.push(x.slice(0, -1), 'r');
        else s.push(x);
      }
      if (i + s.length > chars.length) return null;
      res.push({ w: chars.slice(i, i + s.length).join(''), p: w, s });
      i += s.length;
    }
    return i === chars.length ? res : null;
  }
  return { sylls, tone, plain, align, HZ };
})();
if (typeof module !== 'undefined') module.exports = P;

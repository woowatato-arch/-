// web 폴더를 파일 하나짜리 게임으로 합침:  node 한파일만들기.mjs
import fs from 'fs';
const d = new URL('./web/', import.meta.url), rd = f => fs.readFileSync(new URL(f, d), 'utf8');
let h = rd('index.html');
h = h.replace('<link rel="stylesheet" href="style.css">', () => '<style>' + rd('style.css').replace('lib/bhs.woff2', 'data:font/woff2;base64,' + fs.readFileSync(new URL('lib/bhs.woff2', d)).toString('base64')) + '</style>');
h = h.replace(/<link rel="(apple-touch-icon|manifest)"[^>]*>\n?/g, '');
h = h.replace(/<script src="([^"]+)"><\/script>/g, (_, f) => '<script>' + rd(f).replace(/<\/script/g, '<\\/script') + '</script>');
fs.writeFileSync(new URL('./speedkart.html', import.meta.url), h); console.log('완료', (h.length / 1024).toFixed(0) + 'KB');

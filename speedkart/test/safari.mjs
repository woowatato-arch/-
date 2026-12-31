import { webkit, devices } from 'playwright'; import fs from 'fs';
const V = process.argv[2];
const b = await webkit.launch(), c = await b.newContext({ ...devices[V === '가로' ? 'iPhone 15 landscape' : 'iPhone 15'], deviceScaleFactor: 1 }), p = await c.newPage(); p.on('pageerror', e => console.log('IPHONE', V, '오류', e.message));
await p.route('**/report', async r => { const t = r.request().postData(); if (t.startsWith('shot ')) console.log('PIC', (V === '가로' ? 'land_' : 'port_') + t.slice(5), (await p.screenshot({ type: 'jpeg', quality: 45 })).toString('base64')); else { console.log('IPHONE', V, t); if (t.startsWith('끝')) fs.writeFileSync('out/done', t); } await r.fulfill({ status: 204 }); });
await p.goto('http://127.0.0.1:8123/'); for (let i = 0; i < 60 && !fs.existsSync('out/done'); i++) await p.waitForTimeout(5000); await b.close(); if (!fs.existsSync('out/done') || !fs.readFileSync('out/done', 'utf8').includes('성공')) process.exit(1);

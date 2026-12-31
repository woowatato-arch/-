"""가상 아이폰 시험용: 게임에 점검 코드를 끼워 넣어 보여 주고, 결과와 화면 캡처를 모은다"""
import http.server, subprocess, sys, os, functools
WEB = os.path.join(os.path.dirname(__file__), '..', 'web'); OUT = sys.argv[1]
TEST = open(os.path.join(os.path.dirname(__file__), 'iphone_test.js'), encoding='utf8').read()
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.split('?')[0] in ('/', '/index.html'):
            b = open(WEB + '/index.html', encoding='utf8').read().replace('</body>', '<script>' + TEST + '</script></body>').encode()
            self.send_response(200); self.send_header('Content-Type', 'text/html; charset=utf-8'); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)
        else: super().do_GET()
    def do_POST(self):
        t = self.rfile.read(int(self.headers['Content-Length'])).decode()
        if t.startswith('shot '): subprocess.run(['xcrun', 'simctl', 'io', 'booted', 'screenshot', f'{OUT}/{t[5:]}.png'], capture_output=True)
        else: print('IPHONE', t, flush=True)
        if t.startswith('끝'): open(OUT + '/done', 'w').write(t)
        self.send_response(204); self.end_headers()
http.server.ThreadingHTTPServer(('127.0.0.1', 8123), functools.partial(H, directory=WEB)).serve_forever()

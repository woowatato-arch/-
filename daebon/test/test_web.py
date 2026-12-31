"""대본노트 화면 시험. 휴대폰과 제미나이는 흉내 낸다 (실제 받아쓰기 품질은 시험하지 않음)."""
import json, os, sys
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__)); SHOT = sys.argv[1] if len(sys.argv) > 1 else None
MOCK = r"""
window.T={key:false,files:{},logs:[],asks:[],copied:'',shared:'',saved:null,opened:'',plan:[],pin:null,cancelled:[],share_in:''};
window.Droid={
 info:()=>JSON.stringify({ver:'0.1',phone:'시험 기기',hasKey:T.key,hasPin:!!T.pin,canBio:false,online:true}),
 setKey:k=>{T.key=!!k}, notes:()=>JSON.stringify(Object.values(T.files).map(s=>JSON.parse(s))),
 noteSave:(i,j)=>{T.files[i]=j;return true}, noteDelete:i=>{delete T.files[i];return true},
 log:(k,x,ok)=>T.logs.unshift({t:Date.now(),k,x,ok}), logs:()=>JSON.stringify(T.logs), clearLogs:()=>{T.logs=[]},
 keepOn(){}, copy:t=>{T.copied=t}, paste:()=>'https://youtu.be/dQw4w9WgXcQ?si=abc', share:(a,b)=>{T.shared=b}, saveFile:(n,t)=>{T.saved=[n,t]}, open:u=>{T.opened=u},
 title:(r,v)=>setTimeout(()=>fromPhone('end',r,200,JSON.stringify({title:'<img src=x onerror=window.HACK=1> 시장 떡볶이의 비밀: 육수부터 다릅니다',author_name:'골목 부엌'})),5),
 ask:(r,m,b)=>{b=JSON.parse(b);T.asks.push({m,b});const p=T.plan.shift()||{code:500};
   (async()=>{for(const c of p.chunks||[]){await new Promise(z=>setTimeout(z,p.gap||10));if(T.cancelled.includes(r)){return fromPhone('end',r,-2,'')}
     fromPhone('line',r,JSON.stringify({candidates:[{content:{parts:[{text:c}]},finishReason:c===p.chunks.at(-1)?p.fin:undefined}]}))}
     setTimeout(()=>fromPhone('end',r,p.code??200,p.err||''),5)})()},
 cancel:r=>T.cancelled.push(r), takeShared:()=>{const s=T.share_in;T.share_in='';return s},
 openMusic(){T.music=1}, audioPick(){T.pick=1}, audioStop(){onAudio({st:'stop'})}, audioSave(){T.asave=1;onAudio({st:'saved',ok:true})}, audioPlay(b){T.play=b}, bio(){}, pinSet:p=>/^\d{4,6}$/.test(p)&&(T.pin=p,true), pinCheck:p=>JSON.stringify({ok:p===T.pin,wait:0,left:4}), devClose(){}
};"""
SUM = json.dumps({"lines": ["육수가 맛의 대부분을 정합니다.", "떡은 미리 물에 불려 둡니다.", "양념은 하루 숙성합니다."], "points": ["멸치와 다시마로 40분 끓이기", "고추장 2, 고춧가루 1 비율", "마지막에 불을 줄여 졸이기"]}, ensure_ascii=False)
A = "안녕하세요, 골목 부엌입니다. 오늘은 시장 떡볶이의 비밀을 알려 드리겠습니다.\n\n"
B = "가장 중요한 것은 육수입니다. 멸치와 다시마를 넣고 사십 분 동안 끓여 주세요. 떡은 물에 미리 불려 두면 훨씬 쫄깃합니다."
n = 0
def ok(c, m):
    global n; n += 1; print(('통과 ' if c else '실패 ') + m)
    if not c: raise SystemExit(1)
with sync_playwright() as pw:
    b = pw.chromium.launch(); errs = []
    def page(w=360, pre=''):
        p = b.new_page(viewport={'width': w, 'height': 760}, device_scale_factor=2)
        p.on('pageerror', lambda e: errs.append(str(e))); p.add_init_script(MOCK + pre)
        p.goto('file://' + HERE + '/../web/index.html'); return p
    def shot(p, name, full=False):
        if SHOT: p.screenshot(path=f'{SHOT}/{name}.png', full_page=full)
    def fits(p, m): ok(p.evaluate('document.documentElement.scrollWidth<=innerWidth'), '가로로 넘치지 않음: ' + m)
    plan = lambda p, *x: p.evaluate('x=>{T.plan=x}', list(x))
    until = lambda p, t: p.get_by_text(t).first.wait_for(timeout=6000)
    p = page()
    for u, v in {'https://www.youtube.com/watch?v=dQw4w9WgXcQ': 1, 'https://m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ&t=3s': 1, '이거 봐 https://youtu.be/dQw4w9WgXcQ?si=x': 1, 'https://youtube.com/shorts/dQw4w9WgXcQ?feature=share': 1, 'https://www.youtube.com/live/dQw4w9WgXcQ': 1, 'https://example.com/a': 0, 'https://www.youtube.com/@woowatato': 0, 'https://youtu.be/short': 0}.items():
        ok((p.evaluate('u=>videoId(u)', u) == 'dQw4w9WgXcQ') == bool(v), '주소 알아보기 ' + u)
    ok(p.evaluate("join('오늘은 떡볶이를 만들겠습니다','떡볶이를 만들겠습니다 시작합니다')") == '오늘은 떡볶이를 만들겠습니다 시작합니다', '겹친 말 지우기')
    fits(p, '첫 화면'); shot(p, '1-first')
    p.click('text=열쇠 넣으러 가기'); fits(p, '설정'); shot(p, '2-set', True)
    plan(p, {'chunks': ['확인'], 'fin': 'STOP'}); p.fill('input[type=password]', 'x' * 39); p.click('text=저장하고 확인하기'); until(p, '열쇠가 잘 됩니다.')
    p.click('[aria-label=뒤로]'); p.click('text=붙여넣기')
    plan(p, {'chunks': [A, B, '\n[끝]'], 'fin': 'STOP', 'gap': 500}, {'chunks': [SUM], 'fin': 'STOP'}); p.click('#go')
    p.wait_for_timeout(800); ok(p.locator('#body p').count() >= 1, '받아쓰는 글이 바로 보임'); shot(p, '3-run')
    until(p, '핵심 요약'); ok('[끝]' not in p.inner_text('#body') and '쫄깃합니다' in p.inner_text('#body'), '대본 완성, 끝 표시는 숨김')
    ok(not p.evaluate('window.HACK') and '<img' in p.inner_text('#ttl'), '제목 속 코드가 실행되지 않음')
    a = p.evaluate('T.asks[1]'); ok(a['m'] == 'gemini-3.8-flash' and a['b']['contents'][0]['parts'][0]['fileData']['fileUri'].endswith('v=dQw4w9WgXcQ'), '보내는 내용')
    fits(p, '대본'); p.evaluate("notes[0].title='시장 떡볶이의 비밀: 육수부터 다릅니다';save(notes[0]);draw();scrollTo(0,0)"); shot(p, '4-note', True)
    p.click('.bar >> text=복사'); ok(p.evaluate('T.copied').startswith('안녕하세요'), '복사')
    p.click('.bar >> text=파일 저장'); s = p.evaluate('T.saved'); ok(s[0] == '시장 떡볶이의 비밀 육수부터 다릅니다.txt' and '[요약]' in s[1], '파일 저장')
    p.click('.bar >> text=공유'); ok('youtube.com/watch' in p.evaluate('T.shared'), '공유')
    # 길어서 잘림 → 이어 받기
    p.evaluate('goBack()'); p.fill('#url', 'https://youtu.be/aaaaaaaaaaa'); plan(p, {'chunks': [A + B], 'fin': 'MAX_TOKENS'}); p.click('#go'); until(p, '대본이 길어서'); shot(p, '5-cut')
    plan(p, {'chunks': ['미리 불려 두면 훨씬 쫄깃합니다. 감사합니다.\n[끝]'], 'fin': 'STOP'}, {'chunks': [SUM], 'fin': 'STOP'}); p.click('text=이어서 받아쓰기'); until(p, '핵심 요약')
    ok(p.evaluate('notes[0].text') == A + B + ' 감사합니다.', '이어 받기')
    # 한도 초과, 볼 수 없는 영상, 멈추기, 되풀이, 요약 실패, 끝 표시 없음
    def go(vid, *pl): p.evaluate("show('home')"); p.fill('#url', 'https://youtu.be/' + vid); plan(p, *pl); p.click('#go')
    go('bbbbbbbbbbb', {'code': 429}); until(p, '사용 한도를 넘었습니다'); ok(p.locator('text=설정 열기').count() == 1, '한도 초과 안내')
    go('ccccccccccc', {'code': 403, 'err': 'The caller does not have permission'}); until(p, '이 영상을 읽지 못했습니다'); ok(True, '비공개 영상 안내')
    go('ddddddddddd', {'chunks': [A, B, B, B], 'gap': 700}); p.wait_for_timeout(1000); p.click('text=멈추기'); until(p, '여기서 멈췄습니다'); ok(p.evaluate('notes[0].text').startswith('안녕'), '멈춰도 받은 글은 남음')
    go('eeeeeeeeeee', {'chunks': ['네 그렇습니다 정말 그렇습니다. ' * 20] * 9, 'gap': 60, 'fin': 'STOP'}); until(p, '같은 말이 되풀이'); ok(True, '되풀이 멈춤')
    go('fffffffffff', {'chunks': [A + '\n[끝]'], 'fin': 'STOP'}, {'code': 429}); until(p, '요약이 없습니다'); ok(p.evaluate('notes[0].state') == 'done', '요약이 실패해도 대본은 남음')
    go('ggggggggggg', {'chunks': [A], 'fin': 'STOP'}); until(p, '끝까지 받아썼는지 확실하지'); ok(True, '끝 표시가 없으면 알림')
    go('hhhhhhhhhhh', {'code': 400, 'err': 'thinking_level is not supported'}, {'chunks': ['[말 없음]\n[끝]'], 'fin': 'STOP'}); until(p, '받아쓸 말이 없습니다'); ok(True, '설정 거부 시 다시 시도, 말 없는 영상 안내')
    # 찾기, 지우기, 뒤로
    p.evaluate("show('home')"); fits(p, '목록'); shot(p, '6-list'); p.fill('[type=search]', '떡볶이의 비밀'); c = p.locator('.item').count(); p.fill('[type=search]', '없는말입니다'); ok(c >= 1 and p.locator('.item').count() == 0, '찾기'); p.fill('[type=search]', '')
    c = p.locator('.item').count(); p.locator('.item').first.click(); p.click('[aria-label="이 대본 지우기"]'); p.click('#dlg >> text=지우기'); ok(p.locator('.item').count() == c - 1, '지우기'); ok(p.evaluate('goBack()') is False, '첫 화면에서 뒤로는 앱 닫기')
    # 유튜브 공유
    p.evaluate("T.share_in='https://youtu.be/iiiiiiiiiii?si=1';T.plan=[{chunks:['가나다\\n[끝]'],fin:'STOP'}," + json.dumps({'chunks': [SUM], 'fin': 'STOP'}) + "];onShared()"); until(p, '핵심 요약'); ok(p.evaluate('notes[0].vid') == 'iiiiiiiiiii', '공유로 바로 시작')
    # 음성 고르기
    p.evaluate("show('home')"); p.get_by_role('radio', name='음성').click(); ok(p.locator('#url').count() == 0 and p.locator('text=영상 파일 고르기').count() == 1, '음성 화면으로 바뀜'); fits(p, '음성'); shot(p, '9-audio', True)
    p.click('text=영상 파일 고르기'); ok(p.evaluate('T.pick') == 1, '파일 고르기'); p.evaluate("onAudio({st:'run',name:'내 영상.mp4',pct:0});onAudio({st:'run',name:'내 영상.mp4',pct:40})"); ok(p.evaluate("$('.prog i').style.width") == '40%', '진행 표시')
    p.click('text=멈추기'); ok(p.locator('text=영상 파일 고르기').count() == 1, '음성 멈추기')
    p.evaluate("onAudio({st:'err',why:'none'})"); ok(p.locator('text=이 영상에는 소리가 없습니다.').count() == 1, '소리 없는 영상 안내')
    p.evaluate("onAudio({st:'done',name:'내 영상.m4a',sec:201,size:3355443,mime:'audio/mp4a-latm'})"); p.wait_for_timeout(3200); fits(p, '음성 결과'); shot(p, '10-audio-done', True); ok('3분 21초 · 3.2메가바이트' in p.inner_text('.sum'), '길이와 크기')
    p.click('text=들어 보기'); ok(p.evaluate('T.play') is True, '들어 보기'); p.evaluate("onAudio({st:'played'})"); ok(p.locator('text=들어 보기').count() == 1, '듣기 끝'); p.click('text=음성 파일 저장'); ok(p.evaluate('T.asave') == 1, '음성 저장')
    p.click('text=무료 음악 찾기'); ok(p.evaluate('T.opened').endswith('/audiolibrary'), '무료 음악'); p.click('text=유튜브 뮤직 열기'); ok(p.evaluate('T.music') == 1, '유튜브 뮤직 열기'); p.reload(); ok(p.locator('text=영상 파일 고르기').count() == 1, '고른 쪽을 기억')
    p.get_by_role('radio', name='대본').click(); ok(p.locator('#url').count() == 1, '대본 화면으로 돌아옴')
    # 개발자 화면
    p.evaluate("show('set')"); p.click('text=개발자 화면'); p.fill('#dlg input', '2580'); p.click('#dlg >> text=정하기'); until(p, '점검'); fits(p, '개발자 화면'); shot(p, '7-dev', True)
    p.click('text=저장 확인'); until(p, '저장과 지우기가 잘 됩니다.'); p.click('text=유튜브 연결'); until(p, '유튜브 연결이 잘 됩니다.')
    p.evaluate('goBack()'); p.click('text=개발자 화면'); p.fill('#dlg input', '1111'); p.click('#dlg >> text=들어가기'); ok('맞지 않습니다' in p.inner_text('#dlg'), '틀린 비밀번호 막기'); p.fill('#dlg input', '2580'); p.click('#dlg >> text=들어가기'); until(p, '점검')
    p.evaluate("goBack();show('help')"); fits(p, '설명서'); shot(p, '8-help', True)
    # 받아쓰는 중 앱이 꺼진 경우, 좁은 화면
    q = page(320, ";T.key=true;T.files.z='{\"id\":\"z\",\"vid\":\"zzzzzzzzzzz\",\"at\":1,\"title\":\"제목\",\"ch\":\"\",\"text\":\"중간\",\"state\":\"run\"}'"); q.click('.item'); until(q, '앱이 꺼졌습니다'); fits(q, '좁은 화면'); ok(True, '꺼졌던 작업 되살리기')
    ok(not errs, '화면 오류 없음 ' + str(errs)); b.close()
print(f'모두 {n}개 통과')

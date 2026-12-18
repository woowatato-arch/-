#!/usr/bin/env python3
"""아이패드 정리 도우미용 데이터(feeds.json) 만들기 → 메인서버 phoneclean 파티션에 저장.

  1) URLhaus (abuse.ch) 최근 30일 악성 URL — 링크·스미싱 검사용 (MB_AUTH_KEY 가 있으면 Auth-Key 로 보냄)
  2) 애플 공개 소프트웨어 목록(gdmf.apple.com/v2/pmv) — 기기 코드별 최신 iOS/iPadOS 버전

사용: python3 feeds.py --out feeds.json
"""
import argparse, csv, io, json, os, ssl, sys, urllib.error, urllib.parse, urllib.request, zipfile

UA = {"User-Agent": "phoneclean-feeds/1.0"}
URLHAUS = "https://urlhaus-api.abuse.ch/v2/files/exports/{key}/recent.csv"  # 인증키는 주소 안에
GDMF = "https://gdmf.apple.com/v2/pmv"
APPLE_ROOTS = ["https://www.apple.com/appleca/AppleIncRootCertificate.cer",
               "https://www.apple.com/certificateauthority/AppleRootCA-G2.cer",
               "https://www.apple.com/certificateauthority/AppleRootCA-G3.cer"]
MAX_URLS = 60000


def get(url, headers=None, ctx=None, timeout=90):
    req = urllib.request.Request(url, headers={**UA, **(headers or {})})
    with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
        return r.read()


def urlhaus():
    key = os.environ.get("MB_AUTH_KEY", "").strip()
    if not key:
        raise RuntimeError("abuse.ch 인증키(MB_AUTH_KEY)가 없음")
    try:
        raw = get(URLHAUS.format(key=urllib.parse.quote(key, safe="")))
    except urllib.error.HTTPError as e:  # 오류 메시지에 키가 든 주소가 찍히지 않게
        raise RuntimeError(f"URLhaus 응답 {e.code}") from None
    if raw[:2] == b"PK":  # zip 로 올 때
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            raw = z.read(z.namelist()[0])
    lines = [l for l in raw.decode("utf-8", "replace").splitlines() if l and not l.startswith("#")]
    if lines and lines[0].lower().startswith(("id,", '"id"')):  # 머리줄
        lines = lines[1:]
    out = []
    for r in csv.reader(lines):
        if len(r) < 7:
            continue
        _id, date, url, status, _last, threat, tags = r[:7]
        url = url.strip()
        if not url.lower().startswith(("http://", "https://")) or len(url) > 2000:
            continue
        host = (urllib.parse.urlsplit(url).hostname or "").lower()
        if not host:
            continue
        out.append([url, host, threat or None, tags or None, (date or "")[:10] or None])
        if len(out) >= MAX_URLS:
            break
    if len(out) < 100:
        raise SystemExit(f"URLhaus 데이터가 너무 적음({len(out)}) — 응답 형식 확인 필요")
    return out


def apple_ctx():
    # gdmf.apple.com 은 애플 자체 인증서를 써서, 애플 루트 인증서를 신뢰 목록에 더한다 (검증은 끄지 않음)
    ctx = ssl.create_default_context()
    n = 0
    for u in APPLE_ROOTS:
        try:
            ctx.load_verify_locations(cadata=ssl.DER_cert_to_PEM_cert(get(u))); n += 1
        except Exception as e:
            print("애플 루트 인증서 받기 실패:", u.rsplit("/", 1)[-1], e, file=sys.stderr)
    if not n:
        raise RuntimeError("애플 루트 인증서를 하나도 받지 못함")
    return ctx


def apple_versions():
    try:
        raw = get(GDMF)
    except (ssl.SSLError, urllib.error.URLError):
        raw = get(GDMF, ctx=apple_ctx())
    data = json.loads(raw)
    rows = {}
    for group in ("PublicAssetSets", "AssetSets"):
        for a in (data.get(group) or {}).get("iOS") or []:
            v = a.get("ProductVersion")
            if not v:
                continue
            r = rows.setdefault(v, {"platform": "iOS", "version": v, "build": a.get("Build"),
                                    "posting_date": a.get("PostingDate"), "devices": set()})
            r["devices"].update(a.get("SupportedDevices") or [])
    out = [{**r, "devices": sorted(r["devices"])} for r in rows.values()]
    if not out:
        raise SystemExit("애플 버전 목록이 비어 있음")
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    feeds = {"format": 1}
    try:
        feeds["urls"] = urlhaus()
    except Exception as e:
        print("URLhaus 실패:", e, file=sys.stderr)
    try:
        feeds["os"] = apple_versions()
    except Exception as e:
        print("애플 버전 실패:", e, file=sys.stderr)
    if "urls" not in feeds and "os" not in feeds:
        raise SystemExit("받은 데이터가 없음")
    json.dump(feeds, open(a.out, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    ipad = sorted({r["version"] for r in feeds.get("os", []) if "iPad14,2" in r["devices"]},
                  key=lambda v: [int(x) for x in v.split(".")])
    print(json.dumps({"urls": len(feeds.get("urls", [])), "os_versions": len(feeds.get("os", [])),
                      "ipad_mini6_latest": ipad[-1] if ipad else None}, ensure_ascii=False))


if __name__ == "__main__":
    main()

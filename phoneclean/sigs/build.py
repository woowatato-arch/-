#!/usr/bin/env python3
"""폰 정리 도우미 검사 데이터(signatures.json) 만들기.

출처
  1) AssoEchap/stalkerware-indicators (CC-BY 4.0): 스파이앱·감시앱 패키지명, 서명 인증서(SHA-1), APK 해시(SHA-256)
  2) MalwareBazaar (abuse.ch): 최근 안드로이드 APK 악성 샘플 SHA-256 — 환경변수 MB_AUTH_KEY 가 있을 때만
이전 데이터(--prev)가 있으면 MalwareBazaar 해시를 누적한다 (최대 MAX_MB 개, 최근 것 우선).

사용: python3 build.py --out signatures.json [--prev old.json]
"""
import argparse, csv, datetime, hashlib, io, json, os, sys, urllib.parse, urllib.request

import yaml

BASE = "https://raw.githubusercontent.com/AssoEchap/stalkerware-indicators/master/"
MB_API = "https://mb-api.abuse.ch/api/v1/"
MAX_MB = 60000
UA = {"User-Agent": "phoneclean-sigs/1.0"}


def get(url, data=None, headers=None, timeout=60):
    req = urllib.request.Request(url, data=data, headers={**UA, **(headers or {})})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def hexok(s, n):
    s = (s or "").strip().lower()
    return s if len(s) == n and all(c in "0123456789abcdef" for c in s) else None


def stalkerware():
    pkgs, certs, hashes = {}, {}, {}
    for fname, level in (("ioc.yaml", "danger"), ("watchware.yaml", "warn")):
        data = yaml.safe_load(get(BASE + fname))
        for app in data or []:
            name = app.get("name") or "?"
            kind = app.get("type") or ("stalkerware" if level == "danger" else "watchware")
            for p in app.get("packages") or []:
                pkgs[p.strip()] = [name, kind, level]
            for c in app.get("certificates") or []:
                h = hexok(c, 40)
                if h: certs[h] = [name, kind, level]
    rows = csv.DictReader(io.StringIO(get(BASE + "samples.csv").decode("utf-8", "replace")))
    for r in rows:
        h = hexok(r.get("SHA256"), 64)
        if h: hashes[h] = [r.get("App") or "?", "stalkerware", "danger"]
    if len(pkgs) < 50:
        raise SystemExit("stalkerware 데이터가 너무 적음 — 원본 형식이 바뀌었는지 확인 필요")
    return pkgs, certs, hashes


def malwarebazaar(key):
    body = urllib.parse.urlencode({"query": "get_file_type", "file_type": "apk", "limit": "1000"}).encode()
    res = json.loads(get(MB_API, data=body, headers={"Auth-Key": key}))
    if res.get("query_status") != "ok":
        raise RuntimeError("MalwareBazaar 응답: " + str(res.get("query_status")))
    out = {}
    for d in res.get("data") or []:
        h = hexok(d.get("sha256_hash"), 64)
        if h: out[h] = [d.get("signature") or "Android 악성코드", "malware", "danger", (d.get("first_seen") or "")[:10]]
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--prev")
    a = ap.parse_args()

    pkgs, certs, hashes = stalkerware()

    mb = {}
    if a.prev and os.path.exists(a.prev):
        try:
            old = json.load(open(a.prev, encoding="utf-8"))
            mb = {k: v for k, v in (old.get("hashes") or {}).items() if v and v[1] == "malware"}
        except Exception as e:
            print("이전 데이터 읽기 실패:", e, file=sys.stderr)
    mb_status = "키 없음"
    key = os.environ.get("MB_AUTH_KEY", "").strip()
    if key:
        try:
            new = malwarebazaar(key); mb.update(new); mb_status = f"오늘 {len(new)}개 받음"
        except Exception as e:
            mb_status = "실패: " + str(e)[:80]
    if len(mb) > MAX_MB:  # 최근 것 우선으로 자르기
        mb = dict(sorted(mb.items(), key=lambda kv: kv[1][3] if len(kv[1]) > 3 else "", reverse=True)[:MAX_MB])
    hashes.update({k: v[:3] for k, v in mb.items()})
    # 다음 날 누적을 위해 MalwareBazaar 항목은 날짜까지 보관
    for k, v in mb.items(): hashes[k] = v

    now = datetime.datetime.now(datetime.timezone.utc)
    sig = {
        "format": 1,
        "version": now.strftime("%Y.%m.%d.%H%M"),
        "date": now.isoformat(timespec="seconds"),
        "sources": {
            "stalkerware-indicators": "AssoEchap, CC-BY 4.0",
            "malwarebazaar": mb_status,
        },
        "counts": {"packages": len(pkgs), "certs": len(certs), "hashes": len(hashes), "malwarebazaar": len(mb)},
        "packages": pkgs, "certs": certs, "hashes": hashes,
    }
    body = json.dumps(sig, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
    open(a.out, "w", encoding="utf-8").write(body)
    open(a.out + ".sha256", "w").write(hashlib.sha256(body.encode()).hexdigest() + "\n")
    print(json.dumps(sig["counts"], ensure_ascii=False), sig["sources"]["malwarebazaar"])


if __name__ == "__main__":
    main()

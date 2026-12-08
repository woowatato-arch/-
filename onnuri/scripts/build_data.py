"""공공데이터포털에서 온누리상품권 가맹점 현황 + 전국전통시장표준데이터를 받아
앱이 읽는 onnuri_data.json 으로 합칩니다.  사용: python build_data.py <출력경로>"""
import csv, io, json, re, sys, time
import requests

BASE = "https://www.data.go.kr"
S = requests.Session()
S.headers.update({"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124 Safari/537.36",
                  "X-Requested-With": "XMLHttpRequest"})
AJ = {"Content-Type": "application/x-www-form-urlencoded; charset=UTF-8"}


def merchants():
    S.get(f"{BASE}/data/3060079/fileData.do", timeout=60)
    r = S.post(f"{BASE}/tcs/dss/selectFileDataDownload.do", headers=AJ, timeout=60, data={
        "publicDataDetailPk": "uddi:2fec9daf-aa5a-4139-9109-e5541b4a6bae", "publicDataPk": "3060079",
        "atchFileId": "", "fileDetailSn": "1", "publicDataTyCode": "PR0051"})
    j = r.json()
    fid, sn = j["atchFileId"], j["fileDetailSn"]
    name = j.get("dataSetFileDetailInfo", {}).get("dataNm") or "전국 온누리상품권 가맹점 현황"
    c = S.post(f"{BASE}/cmm/cmm/check-limit.json", headers=AJ, data={"atchFileId": fid, "fileDetailSn": sn}, timeout=60).json()
    if c.get("needCaptcha"):
        raise RuntimeError("captcha required")
    b = S.get(f"{BASE}/cmm/cmm/fileDownload.do", params={"atchFileId": fid, "fileDetailSn": sn, "dataNm": name}, timeout=300).content
    try:
        t = b.decode("utf-8-sig")
    except UnicodeDecodeError:
        t = b.decode("cp949")
    return name, list(csv.reader(io.StringIO(t)))


def markets():
    h = S.get(f"{BASE}/download/columList.json", params={"pk": "15012894", "ext": "JSON"}, timeout=60).json()
    tv = h["tableVO"]
    codes = [c["columCode"] for c in h["columList"]]
    names = [c["columNm"] for c in h["columList"]]
    out, total, page = [], int(h["totalCount"]), 1
    while len(out) < total:
        params = [("colNmList", x) for x in tv["colNmList"]] + [("totalCount", total), ("svcTableNm", tv["svcTableNm"]), ("perPage", 10000), ("page", page)]
        rows = S.get(f"{BASE}/download/standard.json", params=params, timeout=120).json()
        if not rows:
            break
        for r in rows:
            out.append({names[i]: (r.get(k) or "") for i, k in enumerate(codes)})
        page += 1
    return out


SN = {'서울특별시': '서울', '부산광역시': '부산', '대구광역시': '대구', '인천광역시': '인천', '광주광역시': '광주', '대전광역시': '대전',
      '울산광역시': '울산', '세종특별자치시': '세종', '경기도': '경기', '강원도': '강원', '강원특별자치도': '강원', '충청북도': '충북',
      '충청남도': '충남', '전라북도': '전북', '전북특별자치도': '전북', '전라남도': '전남', '경상북도': '경북', '경상남도': '경남', '제주특별자치도': '제주'}


def nm(s):
    s = re.sub(r"\(.*?\)", "", s)
    s = re.sub(r"[\s·.]", "", s)
    s = re.sub(r"(전통|재래|공설|상설|종합|민속)?(시장|5일장|오일장)$", "", s)
    return re.sub(r"골목형상점가$|상점가$", "", s)


def main(out_path):
    name, rows = merchants()
    try:
        mk = markets()
    except Exception as e:  # 시장 좌표는 없어도 앱은 동작
        print("markets failed:", e)
        mk = []
    by = {}
    for m in mk:
        a = m.get("소재지도로명주소") or m.get("소재지지번주소") or ""
        s = SN.get(a.split(" ")[0], a.split(" ")[0])
        if s in ("광주", "전남"):
            s = "전남광주"
        by.setdefault(s, []).append((m, nm(m["시장명"]), m["시장명"].replace(" ", "")))

    def find(sd, mn):
        L = by.get(sd, [])
        cands = [mn] + [re.sub(r"^구\s*", "", x) for x in re.findall(r"\((.*?)\)", mn)]
        for c in cands:
            n, raw = nm(c), c.replace(" ", "")
            for m, xn, xr in L:
                if xr == raw or (len(n) >= 2 and xn == n):
                    return m
            n2 = nm(re.sub(r"^\S+\s", "", c, count=1))
            if len(n2) >= 2 and n2 != n:
                for m, xn, xr in L:
                    if xn == n2:
                        return m
            for m, xn, xr in L:
                a, b = (xn, n) if len(xn) < len(n) else (n, xn)
                if len(a) >= 4 and a in b:
                    return m
        return None

    h = [x.strip().lstrip("﻿") for x in rows[0]]
    col = lambda p: next(i for i, x in enumerate(h) if re.search(p, x))
    iN, iM, iA, iI, iP, iD, iY = col("가맹점명"), col("시장|상점가"), col("소재지"), col("취급"), col("지류"), col("디지털|모바일"), col("년도|연도")
    M, S_, idx = [], [], {}
    for r in rows[1:]:
        if len(r) <= max(iN, iM, iA, iI, iP, iD, iY) or not r[iN].strip():
            continue
        sd, mn = r[iA].strip(), r[iM].strip()
        k = sd + "|" + mn
        if k not in idx:
            idx[k] = len(M)
            g = find(sd, mn)
            if g:
                try:
                    la, ln = round(float(g["위도"]), 5), round(float(g["경도"]), 5)
                    M.append([sd, mn, g.get("소재지도로명주소") or g.get("소재지지번주소"), la, ln, g.get("시장개설주기", ""), 1 if g.get("주차장보유여부") == "Y" else 0])
                except (ValueError, TypeError):
                    M.append([sd, mn])
            else:
                M.append([sd, mn])
        y = re.sub(r"\D", "", r[iY])
        S_.append([r[iN].strip(), idx[k], r[iI].strip(), (1 if r[iP].strip() == "Y" else 0) + (2 if r[iD].strip() == "Y" else 0), int(y) if y else 0])
    src = (name if name.startswith("소상공인") else "소상공인시장진흥공단 " + name) + (" · 전국전통시장표준데이터" if mk else "")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"src": src, "m": M, "s": S_, "built": time.strftime("%Y-%m-%d")}, f, ensure_ascii=False, separators=(",", ":"))
    print(f"shops={len(S_)} markets={len(M)} withCoords={sum(1 for m in M if len(m) > 2)} std={len(mk)}")


if __name__ == "__main__":
    main(sys.argv[1])

// 폰 정리 도우미 검사 데이터 입출력 (메인서버 phoneclean 파티션)
// GET  : 현재 검사 데이터 버전 정보 (공개)
// POST : 새 signatures.json 저장 — GitHub Actions OIDC 토큰(woowatato-arch/- 의 phoneclean-sigs 워크플로, main)만 허용
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5";

const ISS = "https://token.actions.githubusercontent.com";
const JWKS = createRemoteJWKSet(new URL(ISS + "/.well-known/jwks"));
const REPO = "woowatato-arch/-";
const WF = REPO + "/.github/workflows/phoneclean-sigs.yml@refs/heads/main";
const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { db: { schema: "phoneclean" } });
const json = (o: unknown, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "Content-Type": "application/json" } });
const HEX = /^[0-9a-f]+$/;

async function sha256(t: string) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(t));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method === "GET") {
    const { data, error } = await sb.from("sig_versions").select("version,created_at,counts,sources,sha256,size_bytes").order("created_at", { ascending: false }).limit(1);
    if (error) return json({ error: error.message }, 500);
    return json({ latest: data?.[0] ?? null });
  }
  if (req.method !== "POST") return json({ error: "method" }, 405);

  // 1) GitHub OIDC 확인
  const tok = (req.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
  let claims: Record<string, unknown>;
  try {
    claims = (await jwtVerify(tok, JWKS, { issuer: ISS, audience: "phoneclean-sigs" })).payload as Record<string, unknown>;
  } catch (_e) { return json({ error: "unauthorized" }, 401); }
  if (claims.repository !== REPO || claims.workflow_ref !== WF) return json({ error: "forbidden" }, 403);

  // 2) 데이터 검사
  const text = await req.text();
  if (text.length > 45 * 1024 * 1024) return json({ error: "too large" }, 413);
  let sig: any;
  try { sig = JSON.parse(text); } catch (_e) { return json({ error: "bad json" }, 400); }
  if (sig.format !== 1 || !sig.version || Object.keys(sig.packages || {}).length < 50 || !sig.certs || !sig.hashes) return json({ error: "bad format" }, 400);

  // 3) 지표 테이블 갱신 (이번 목록에 없는 항목은 지움)
  const start = new Date().toISOString();
  const rows: any[] = [];
  const add = (kind: string, map: Record<string, any[]>, len: number) => {
    for (const [k, v] of Object.entries(map)) {
      const val = kind === "package" ? k.trim() : k.toLowerCase();
      if (!val || val.length > 300 || (kind !== "package" && (val.length !== len || !HEX.test(val)))) continue;
      const cat = String(v?.[1] ?? "stalkerware");
      rows.push({ kind, value: val, name: v?.[0] ?? null, category: cat, level: v?.[2] === "warn" ? "warn" : "danger",
        source: cat === "malware" ? "malwarebazaar" : "stalkerware-indicators", first_seen: v?.[3] || null, updated_at: start });
    }
  };
  add("package", sig.packages, 0); add("cert", sig.certs, 40); add("hash", sig.hashes, 64);
  for (let i = 0; i < rows.length; i += 1000) {
    const { error } = await sb.from("indicators").upsert(rows.slice(i, i + 1000), { onConflict: "kind,value" });
    if (error) return json({ error: "upsert: " + error.message }, 500);
  }
  const del = await sb.from("indicators").delete({ count: "exact" }).lt("updated_at", start);
  if (del.error) return json({ error: "cleanup: " + del.error.message }, 500);

  // 4) 앱이 받을 파일 저장 (공개 버킷)
  const hash = await sha256(text);
  const st = sb.storage.from("phoneclean");
  const up1 = await st.upload("signatures.json", new Blob([text], { type: "application/json" }), { upsert: true, cacheControl: "300", contentType: "application/json" });
  if (up1.error) return json({ error: "storage: " + up1.error.message }, 500);
  const up2 = await st.upload("signatures.json.sha256", new Blob([hash + "\n"], { type: "text/plain" }), { upsert: true, cacheControl: "300", contentType: "text/plain" });
  if (up2.error) return json({ error: "storage: " + up2.error.message }, 500);

  // 5) 버전 기록
  const runUrl = claims.run_id ? `https://github.com/${REPO}/actions/runs/${claims.run_id}` : null;
  const { error: ve } = await sb.from("sig_versions").upsert({ version: sig.version, counts: sig.counts, sources: sig.sources, sha256: hash, size_bytes: text.length, run_url: runUrl });
  if (ve) return json({ error: "version: " + ve.message }, 500);
  // hub.partitions.updated_at 은 DB 트리거(phoneclean.touch_hub)가 갱신

  return json({ ok: true, version: sig.version, rows: rows.length, removed: del.count ?? 0, sha256: hash });
});


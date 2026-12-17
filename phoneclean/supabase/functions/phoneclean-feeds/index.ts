// 아이패드 정리 도우미 데이터 저장 (메인서버 phoneclean 파티션: bad_urls, os_versions)
// POST : feeds.json — GitHub Actions OIDC 토큰(woowatato-arch/- 의 phoneclean-sigs 워크플로, main)만 허용
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5";

const ISS = "https://token.actions.githubusercontent.com";
const JWKS = createRemoteJWKSet(new URL(ISS + "/.well-known/jwks"));
const REPO = "woowatato-arch/-";
const WF = REPO + "/.github/workflows/phoneclean-sigs.yml@refs/heads/main";
const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { db: { schema: "phoneclean" } });
const json = (o: unknown, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "Content-Type": "application/json" } });
const day = (v: unknown) => (typeof v === "string" && /^\d{4}-\d{2}-\d{2}/.test(v) ? v.slice(0, 10) : null);

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  const tok = (req.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
  let claims: Record<string, unknown>;
  try {
    claims = (await jwtVerify(tok, JWKS, { issuer: ISS, audience: "phoneclean-sigs" })).payload as Record<string, unknown>;
  } catch (_e) { return json({ error: "unauthorized" }, 401); }
  if (claims.repository !== REPO || claims.workflow_ref !== WF) return json({ error: "forbidden" }, 403);

  const text = await req.text();
  if (text.length > 30 * 1024 * 1024) return json({ error: "too large" }, 413);
  let f: any;
  try { f = JSON.parse(text); } catch (_e) { return json({ error: "bad json" }, 400); }
  if (f.format !== 1) return json({ error: "bad format" }, 400);
  const start = new Date().toISOString();
  const res: Record<string, unknown> = { ok: true };

  // 1) 악성 URL (URLhaus) — 이번 목록에 없는 옛 항목은 지움
  if (Array.isArray(f.urls) && f.urls.length >= 100) {
    const rows = f.urls
      .filter((r: any) => Array.isArray(r) && typeof r[0] === "string" && /^https?:\/\//i.test(r[0]) && r[0].length <= 2000 && typeof r[1] === "string")
      .map((r: any) => ({ url: r[0], host: String(r[1]).toLowerCase().slice(0, 255), threat: r[2] ?? null, tags: r[3] ?? null,
        date_added: day(r[4]), source: "urlhaus", updated_at: start }));
    for (let i = 0; i < rows.length; i += 1000) {
      const { error } = await sb.from("bad_urls").upsert(rows.slice(i, i + 1000), { onConflict: "url" });
      if (error) return json({ error: "urls: " + error.message }, 500);
    }
    const del = await sb.from("bad_urls").delete({ count: "exact" }).eq("source", "urlhaus").lt("updated_at", start);
    if (del.error) return json({ error: "urls cleanup: " + del.error.message }, 500);
    res.urls = rows.length; res.urls_removed = del.count ?? 0;
  }

  // 2) 애플 OS 버전
  if (Array.isArray(f.os) && f.os.length) {
    const rows = f.os
      .filter((r: any) => r && /^\d+(\.\d+){0,3}$/.test(String(r.version)))
      .map((r: any) => ({ platform: "iOS", version: String(r.version), build: r.build ?? null, posting_date: day(r.posting_date),
        devices: (Array.isArray(r.devices) ? r.devices : []).map(String).slice(0, 500), updated_at: start }));
    const { error } = await sb.from("os_versions").upsert(rows, { onConflict: "platform,version" });
    if (error) return json({ error: "os: " + error.message }, 500);
    res.os_versions = rows.length;
  }
  return json(res);
});

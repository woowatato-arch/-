package com.siwhan.earphone

/**
 * 이어폰 와이파이 보관함 규칙 (2026-12-21 GlassX 가져오기 기록 분석, v1.1)
 *  - 블루투스 39 30 → 이어폰 핫스팟 켜짐, 이어서 25 [와이파이 이름] (예: DH-TwI-6A463C)       [확인]
 *  - 이어폰 주소 192.168.169.1:80, 로그인 없이 바로 받기                                      [확인]
 *  - 사진 /EVENT/{17자리 시각}.jpg · 동영상 /LOOP/{…}.mp4 · 녹음 /AAC/{…}.aac                 [확인]
 *  - 작은 사진 /app/getthumbnail?file=EVENT/…jpg                                             [확인]
 *  - 끝: 블루투스 44 30 00 → 와이파이 꺼짐, 새 파일 수 0                                       [확인]
 *  - 파일 목록 주소·지우기 주소는 기록에 없음 → 후보를 차례로 시험                              [미확인]
 */
object EarCam {
    const val HOST = "http://192.168.169.1"

    val WIFI_ON: ByteArray get() = Protocol.cmd(0x39, 0x30)
    val WIFI_OFF: ByteArray get() = Protocol.cmd(0x44, 0x30, 0x00)

    data class Media(val path: String) {
        val name: String get() = path.substringAfterLast('/')
        val ext: String get() = name.substringAfterLast('.', "").lowercase()
        val isPhoto: Boolean get() = ext == "jpg" || ext == "jpeg"
        val isVideo: Boolean get() = ext == "mp4" || ext == "mov"
        val takenAt: Long? get() = EarCam.takenAt(name)
    }

    /** 파일 목록 후보 (앞에서부터 시험, 찾은 것은 모두 합침). folder 힌트는 이름만 돌아올 때 폴더를 붙이는 데 씀 */
    val LIST_CANDIDATES: List<Pair<String, String?>> = listOf(
        "/app/getfilelist?folder=event&start=0&end=999" to "EVENT",
        "/app/getfilelist?folder=loop&start=0&end=999" to "LOOP",
        "/app/getfilelist?folder=photo&start=0&end=999" to "EVENT",
        "/app/getfilelist" to null,
        "/EVENT/" to "EVENT",
        "/LOOP/" to "LOOP",
    )

    /** 지우기 후보 [미확인] */
    fun deleteCandidates(path: String): List<String> = listOf(
        "/app/deletefile?file=$path",
        "/app/deletefile?file=/$path",
    )

    fun url(path: String) = "$HOST/" + path.trimStart('/')

    private val ITEM = Regex("""(?i)(?:\b(EVENT|LOOP|PHOTO|EMR|PARK|VIDEO|AAC)/)?\b(\d{14,17}[A-Za-z0-9_]*\.(jpg|jpeg|mp4|mov|aac))""")

    fun folderFor(ext: String): String = when (ext.lowercase()) {
        "mp4", "mov" -> "LOOP"
        "aac" -> "AAC"
        else -> "EVENT"
    }

    /** 응답 글(JSON·XML·HTML 무엇이든)에서 파일 경로를 뽑는다. 중복 제거, 순서 유지 */
    fun parseList(text: String, folderHint: String? = null): List<Media> {
        val out = LinkedHashMap<String, Media>()
        for (m in ITEM.findAll(text)) {
            val name = m.groupValues[2]
            val ext = m.groupValues[3]
            // 폴더가 같이 오면 그대로, 이름만 오면 확장자로 (jpg=EVENT, mp4=LOOP, aac=AAC — 기록과 같음)
            val folder = m.groupValues[1].ifEmpty { null }?.uppercase() ?: folderHint?.takeIf { it == folderFor(ext) } ?: folderFor(ext)
            val p = "$folder/$name"
            out.putIfAbsent(p, Media(p))
        }
        return out.values.toList()
    }

    /**
     * 제조사 앱이 갤러리에 저장한 이름 → 보관함 이름 (v1.2).
     * 예: DH-261221-063610736-20261221063610736.jpg → 20261221063610736.jpg (이어폰 원래 이름과 같게 맞춰 중복을 막음)
     * 사진·동영상이 아니거나 형식이 다르면 null
     */
    fun vaultName(galleryName: String): String? {
        val m = Regex("""(?i)^DH-.*?(\d{17})\.(jpg|jpeg|mp4|mov)$""").find(galleryName) ?: return null
        return m.groupValues[1] + "." + m.groupValues[2].lowercase()
    }

    /** 보관함에 넣을 것: 사진·동영상만 (녹음 제외) */
    fun wanted(m: Media) = m.isPhoto || m.isVideo

    /** 20261221063610736 → 그 시각(밀리초). 14자리 이상이면 초까지 */
    fun takenAt(name: String): Long? {
        val d = Regex("""^(\d{14})(\d{0,3})""").find(name) ?: return null
        return try {
            val f = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US)
            f.isLenient = false
            val base = f.parse(d.groupValues[1])?.time ?: return null
            base + (d.groupValues[2].ifEmpty { "0" }.padEnd(3, '0').toInt())
        } catch (_: Exception) { null }
    }

    /** 지우기 응답이 성공처럼 보이는지 (확인은 목록을 다시 받아서 함) */
    fun deleteLooksOk(code: Int, body: String): Boolean {
        if (code !in 200..299) return false
        val b = body.lowercase()
        if (b.contains("fail") || b.contains("error") || b.contains("not found")) return false
        if (Regex(""""?result"?\s*[:=]\s*"?-?[1-9]""").containsMatchIn(b)) return false
        return true
    }
}

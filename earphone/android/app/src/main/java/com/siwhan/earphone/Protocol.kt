package com.siwhan.earphone

/**
 * M89S 통신 규칙 (2026-12-19 블루투스 기록 분석 결과)
 *  폰 → 이어폰 : AB 55 [길이 2바이트] [명령] [데이터…] [합계]
 *  이어폰 → 폰 : AC 55 [길이 2바이트] [명령] [데이터…] [합계]
 *  이어폰 → 폰 사진 : 52 58 [길이] [명령 97/98/99] … [합계] 58 52
 *  길이 = 명령 + 데이터 + 합계 바이트 수, 합계 = (명령 + 데이터) 하위 8비트
 */
object Protocol {

    /** 기록에서 실제로 쓰인 것만 넣는다. 확인 안 된 명령은 보내지 않는다. */
    fun cmd(cmd: Int, vararg data: Int): ByteArray {
        val body = byteArrayOf(cmd.toByte()) + data.map { it.toByte() }.toByteArray()
        val sum = body.sumOf { it.toInt() and 0xFF } and 0xFF
        val len = body.size + 1
        return byteArrayOf(0xAB.toByte(), 0x55, (len shr 8).toByte(), len.toByte()) + body + sum.toByte()
    }

    val BATTERY = cmd(0x17, 0x00)      // 응답: 17 + 배터리(ASCII 두 글자)
    /** GlassX가 연결 직후 보낸 순서 그대로 (2026-12-19 07:23:45~47 기록). 시간 동기화는 현재 시각으로 채운다. */
    fun genimiroInit(): List<Pair<String, ByteArray>> {
        val c = java.util.Calendar.getInstance()
        return listOf(
            "배터리 17" to cmd(0x17, 0x00),
            "설정 목록 48" to cmd(0x48, 0x00),
            "기기 정보 64" to cmd(0x64),
            "95" to cmd(0x95, 0x00),
            "55" to cmd(0x55, 0x00),
            "상태 45" to cmd(0x45, 0x00),
            "기기 정보 64" to cmd(0x64),
            "배터리 17" to cmd(0x17, 0x00),
            "시간 동기화 59" to cmd(0x59, c.get(java.util.Calendar.YEAR) - 2000, c.get(java.util.Calendar.MONTH) + 1,
                c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND)),
        )
    }

    val AI_PHOTO = cmd(0x22, 0x31)     // GlassX 기록 07:24:40에서 확인: 사진을 블루투스로 보내 줌

    data class Frame(val cmd: Int, val data: ByteArray, val checksumOk: Boolean)

    fun parseAc55(v: ByteArray): Frame? {
        if (v.size < 6 || (v[0].toInt() and 0xFF) != 0xAC || (v[1].toInt() and 0xFF) != 0x55) return null
        val len = ((v[2].toInt() and 0xFF) shl 8) or (v[3].toInt() and 0xFF)
        if (len < 2 || 4 + len > v.size) return null
        val body = v.copyOfRange(4, 4 + len)
        val sum = body.copyOfRange(0, body.size - 1).sumOf { it.toInt() and 0xFF } and 0xFF
        return Frame(body[0].toInt() and 0xFF, body.copyOfRange(1, body.size - 1), sum == (body.last().toInt() and 0xFF))
    }

    /** 이름이 붙은 명령. [확인]은 기록·화면과 맞춰 본 것, [추정]은 아직 검증 전. */
    fun name(cmd: Int): String = when (cmd) {
        0x17 -> "배터리 [확인]"
        0x59 -> "시간 동기화 [확인]"
        0xF8 -> "버튼 (01=뒤쪽, 00=앞쪽) [추정]"
        0x97 -> "마이크 켜짐 [추정]"
        0x51 -> "마이크 꺼짐 [추정]"
        0x53 -> "주기 신호(배터리%) [추정]"
        0xFC -> "새 신호 FC (터치 영역?) [미확인]"
        0x46 -> "음성(Opus) [확인]"
        0x22 -> "사진 촬영 [확인]"
        0x42 -> "촬영 완료 [추정]"
        0x45 -> "상태 ([7]=재생 중) [확인]"
        0x69 -> "음량 보고 [확인]"
        0x56 -> "AI 대화 종료 [추정]"
        0x48 -> "설정 목록 [추정]"
        0x64 -> "기기 정보 [추정]"
        0x95, 0x55, 0x01, 0x02, 0x04, 0x06, 0x07, 0x08, 0x09, 0x10, 0x11, 0x61 -> "설정값 [미확인]"
        else -> "★ 새 명령"
    }

    fun hex(b: ByteArray, max: Int = 64): String {
        val s = b.take(max).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        return if (b.size > max) "$s …(+${b.size - max})" else s
    }

    fun ascii(b: ByteArray): String =
        b.map { val c = it.toInt() and 0xFF; if (c in 0x20..0x7E) c.toChar() else '.' }.joinToString("")
}

package com.siwhan.earphone

/**
 * 이어폰 통신 틀 — AI 안경(M89S)과 같은 방식 (2026-12-20 GlassX 블루투스 기록으로 확인)
 *  폰 → 이어폰 : AB 55 [길이 2B] [명령] [데이터…] [합계]   (특성 핸들 0x000C에 쓰기)
 *  이어폰 → 폰 : AC 55 [길이 2B] [명령] [데이터…] [합계]   (핸들 0x000E 알림)
 *  길이 = 명령 + 데이터 + 합계, 합계 = (명령 + 데이터) 하위 8비트
 */
object Frame {
    fun cmd(cmd: Int, vararg data: Int): ByteArray {
        val body = byteArrayOf(cmd.toByte()) + data.map { it.toByte() }.toByteArray()
        val sum = body.sumOf { it.toInt() and 0xFF } and 0xFF
        val len = body.size + 1
        return byteArrayOf(0xAB.toByte(), 0x55, (len shr 8).toByte(), len.toByte()) + body + sum.toByte()
    }

    class Parsed(val cmd: Int, val data: ByteArray, val checksumOk: Boolean)

    fun parse(v: ByteArray): Parsed? {
        if (v.size < 6 || (v[0].toInt() and 0xFF) != 0xAC || v[1].toInt() != 0x55) return null
        val len = ((v[2].toInt() and 0xFF) shl 8) or (v[3].toInt() and 0xFF)
        if (len < 2 || v.size < 4 + len) return null
        val body = v.copyOfRange(4, 4 + len - 1)
        val sum = body.sumOf { it.toInt() and 0xFF } and 0xFF
        return Parsed(body[0].toInt() and 0xFF, body.copyOfRange(1, body.size), sum == (v[4 + len - 1].toInt() and 0xFF))
    }

    /** 기록에서 GlassX가 실제로 쓴 명령 (뜻은 기록 흐름으로 추정한 것 포함) */
    val PRESETS = listOf(
        "배터리 (17 00)" to cmd(0x17, 0x00),
        "기기 정보 (64)" to cmd(0x64),
        "설정 목록 (48 00)" to cmd(0x48, 0x00),
        "사진 찍기·저장 (22 30)" to cmd(0x22, 0x30),
        "AI용 사진 블루투스로 받기 시도 (22 31, 안경 방식)" to cmd(0x22, 0x31),
        "영상 시작 (34 01) [추정]" to cmd(0x34, 0x01),
        "영상 끝 (34 00) [추정]" to cmd(0x34, 0x00),
        "녹음 시작 (23) [추정]" to cmd(0x23),
        "녹음 끝 (24) [추정]" to cmd(0x24),
        "AI 대화 끝 (56)" to cmd(0x56),
        "파일 개수 (40)" to cmd(0x40),
        "Wi-Fi 켜기 (39 30) [추정]" to cmd(0x39, 0x30),
        "Wi-Fi 끄기·전송 끝 (44 30) [추정]" to cmd(0x44, 0x30),
    )
}

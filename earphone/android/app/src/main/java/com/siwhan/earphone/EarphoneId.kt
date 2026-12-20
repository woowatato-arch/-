package com.siwhan.earphone

/** 이어폰 알아보기 — BLE 이름은 'E12-xxxx' (등록된 일반 블루투스 이름 Glasses_xxxx와 다름, 2026-12-20 기록) */
object EarphoneId {
    fun isEarphone(name: String?): Boolean = name?.startsWith("E12-", ignoreCase = true) == true

    /** 64 응답 데이터: "T2\0\0Y302" → "T2 / Y302" */
    fun model(info64: ByteArray): String =
        String(info64, Charsets.US_ASCII).split('\u0000').filter { it.isNotBlank() }.joinToString(" / ")
}

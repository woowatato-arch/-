package com.siwhan.picklecall

import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 보관 파일 잠그기·풀기 (인터넷을 쓰지 않는다)
 * 모양: "PKCALL1"(7) + 소금값(16) + 시작값(12) + AES-256-GCM으로 잠근 내용
 * 비밀번호는 저장하지 않는다. 틀리거나 파일이 망가졌으면 풀리지 않는다
 */
object Backup {
    private val HEAD = "PKCALL1".toByteArray()
    private const val ROUNDS = 210_000
    const val MIN = 6
    const val MAX_SIZE = 8 * 1024 * 1024

    private fun key(pw: String, salt: ByteArray) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")

    fun seal(text: String, pw: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv)); c.updateAAD(HEAD)
        return HEAD + salt + iv + c.doFinal(text.toByteArray())
    }

    fun isOurs(b: ByteArray) = b.size > 51 && b.copyOf(7).contentEquals(HEAD)

    /** 비밀번호가 틀리면 예외가 난다 */
    fun open(b: ByteArray, pw: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(pw, b.copyOfRange(7, 23)), GCMParameterSpec(128, b.copyOfRange(23, 35))); c.updateAAD(HEAD)
        return String(c.doFinal(b, 35, b.size - 35))
    }

    /**
     * 보관하는 설정 이름과 종류(s 글자, b 켜고 끄기, i 숫자, f 소수).
     * 여기 없는 것은 넣지도 되돌리지도 않는다: 제미나이·카카오·고덕 키, 개발자 비밀번호, 기록, 마지막 목적지
     */
    val KEYS: Map<String, Char> = mapOf(
        "name" to 's', "nameVariants2" to 's', "callWord2" to 's', "callVariants2" to 's', "voiceVecs2" to 's',
        "earVoices2" to 's', "earNames2" to 's', "earMic" to 'b', "threshold2" to 'f', "nearDb2" to 'f', "noiseStrong" to 'b',
        "startOnly" to 'b', "learn" to 'b', "saver" to 'b', "places" to 's', "place" to 's', "trials" to 's',
        "beep" to 'b', "beepVol" to 'i', "beepBoost" to 'i', "beepRoute" to 's', "cmdWaitSec" to 'i', "keepNotify" to 'b',
        "navApp" to 's', "navConfirm" to 'b', "navAutoTap" to 'b', "geminiOn" to 'b',
        "targetPkg" to 's', "targetLabel" to 's', "tapTexts" to 's', "tapId" to 's', "tapDesc" to 's', "tapFx" to 'f', "tapFy" to 'f',
        "micId" to 's', "micDesc" to 's', "micFx" to 'f', "micFy" to 'f', "endId" to 's', "endDesc" to 's', "endFx" to 'f', "endFy" to 'f',
        "spkId" to 's', "spkDesc" to 's', "spkFx" to 'f', "spkFy" to 'f')

    /** 저장된 값 가운데 보관할 것만 모은다 */
    fun pack(all: Map<String, *>): JSONObject {
        val o = JSONObject()
        KEYS.forEach { (k, t) ->
            when (val v = all[k]) {
                is String -> if (t == 's') o.put(k, v)
                is Boolean -> if (t == 'b') o.put(k, v)
                is Int -> if (t == 'i') o.put(k, v)
                is Float -> if (t == 'f') o.put(k, v.toDouble())
            }
        }
        return o
    }
}

package com.siwhan.earphone

import java.util.concurrent.CopyOnWriteArrayList

/**
 * 블루투스 연결은 MainActivity가 쥐고 있다. 보관함 화면(VaultActivity)이 명령을 보내고
 * 응답 신호를 받을 수 있게 이어 주는 다리 (v1.1).
 */
object EarBridge {
    /** 보내기: 연결돼 있으면 true */
    @Volatile var sender: ((ByteArray, String) -> Boolean)? = null
    @Volatile var logger: ((String) -> Unit)? = null
    private val listeners = CopyOnWriteArrayList<(Protocol.Frame) -> Unit>()

    @Volatile var isLinked: () -> Boolean = { false }
    val connected: Boolean get() = sender != null && isLinked()

    fun send(bytes: ByteArray, label: String): Boolean = sender?.invoke(bytes, label) ?: false
    fun log(s: String) { logger?.invoke(s) }
    fun listen(l: (Protocol.Frame) -> Unit) { listeners += l }
    fun unlisten(l: (Protocol.Frame) -> Unit) { listeners -= l }
    fun onFrame(f: Protocol.Frame) { listeners.forEach { runCatching { it(f) } } }
}

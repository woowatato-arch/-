package com.siwhan.earphone

/** 알림 켜기(CCCD 쓰기)를 한 번에 하나씩. 실패해도 다음으로 넘어가고 실패 목록에 남긴다 */
class DescriptorQueue(private val write: (String) -> Boolean) {
    private val todo = ArrayDeque<String>()
    private var current: String? = null
    val failed = mutableListOf<String>()
    var finished = false
        private set

    fun start(uuids: List<String>) {
        todo.clear(); todo.addAll(uuids); failed.clear(); finished = false; current = null
        next()
    }

    fun onDone(uuid: String, ok: Boolean) {
        if (uuid != current) return
        if (!ok) failed += uuid
        current = null
        next()
    }

    private fun next() {
        while (todo.isNotEmpty()) {
            val u = todo.removeFirst()
            if (write(u)) { current = u; return }
            failed += u
        }
        finished = true
    }
}

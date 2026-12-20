package com.siwhan.earphone

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** AI 이어폰 v0.1 — 1단계 진단 앱 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "AI 이어폰 v0.1"; textSize = 22f; setPadding(48, 96, 48, 48) })
    }
}

package com.dsh.edge0mgr

import android.content.Context
import androidx.core.content.edit

/**
 * 启动参数的持久化 —— 改一次就一直生效，不必每次启动重调。
 * 推荐默认值依据真机实测：解码 11.66 tok/s、输入 prefill 37 tok/s。
 */
object Prefs {
    private const val FILE = "edge0_prefs"
    private const val K_PORT = "port"
    private const val K_MAX = "max_tokens"
    private const val K_CTX = "context"
    private const val K_SLOTS = "expert_slots"
    private const val K_THINK = "thinking_off"

    const val DEFAULT_PORT = 18080
    const val DEFAULT_MAX_TOKENS = 256      // 0 会不限长度，容易等 90 秒以上
    const val DEFAULT_CONTEXT = 8192        // 默认 16384 的首字代价太大
    const val DEFAULT_EXPERT_SLOTS = 4
    const val DEFAULT_THINKING_OFF = true   // 模型默认 thinking=false，保持一致

    fun load(ctx: Context): LaunchParams {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return LaunchParams(
            port = sp.getInt(K_PORT, DEFAULT_PORT),
            maxTokens = sp.getInt(K_MAX, DEFAULT_MAX_TOKENS),
            context = sp.getInt(K_CTX, DEFAULT_CONTEXT),
            expertSlots = sp.getInt(K_SLOTS, DEFAULT_EXPERT_SLOTS),
            thinkingOff = sp.getBoolean(K_THINK, DEFAULT_THINKING_OFF)
        )
    }

    fun save(ctx: Context, p: LaunchParams) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putInt(K_PORT, p.port)
            putInt(K_MAX, p.maxTokens)
            putInt(K_CTX, p.context)
            putInt(K_SLOTS, p.expertSlots)
            putBoolean(K_THINK, p.thinkingOff)
        }
    }

    /** 一键回到推荐值，并立即落盘。 */
    fun reset(ctx: Context): LaunchParams {
        val p = LaunchParams(
            DEFAULT_PORT, DEFAULT_MAX_TOKENS, DEFAULT_CONTEXT, DEFAULT_EXPERT_SLOTS, DEFAULT_THINKING_OFF
        )
        save(ctx, p)
        return p
    }
}

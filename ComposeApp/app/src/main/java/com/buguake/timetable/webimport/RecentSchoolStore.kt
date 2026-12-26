package com.buguake.timetable.webimport

import android.content.Context

/**
 * 最近访问学校持久化（SharedPreferences，最多 5 条，存学校 id）。
 * 从学校选择界面中抽离，UI 层不再直接读写 SharedPreferences。
 */
object RecentSchoolStore {
    private const val PREFS = "webimport_prefs"
    private const val KEY = "recent_schools"

    fun ids(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    fun touch(context: Context, id: String): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = (listOf(id) + ids(context).filter { it != id }).take(5)
        prefs.edit().putString(KEY, next.joinToString(",")).apply()
        return next
    }

    fun remove(context: Context, id: String): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = ids(context).filter { it != id }
        prefs.edit().putString(KEY, next.joinToString(",")).apply()
        return next
    }
}

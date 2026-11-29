package com.waytrace.android.data

import android.content.Context
import com.waytrace.android.core.PlaceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 自定义常用地点类型：第一层菜单显示哪些类型、按什么顺序。
 *
 * 存的是 [PlaceType.raw]，逗号分隔，保持顺序。
 * 与 iOS `PlaceCategoryPreferences`（key `wt16.place.pinnedCategories`）同一语义，
 * 默认值也一致：家 / 公司 / 学校 / 餐饮 / 咖啡 / 商场 / 酒店 / 景点。
 */
object PlaceCategoryPrefs {

    private const val NAME = "waytrace_place_prefs"
    private const val KEY_PINNED = "wt16.place.pinnedCategories"

    private val _pinned = MutableStateFlow<List<PlaceType>>(PlaceType.pinnedDefault)
    val pinned: StateFlow<List<PlaceType>> = _pinned.asStateFlow()

    private var appContext: Context? = null

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        _pinned.value = read()
    }

    private fun prefs() =
        (appContext ?: throw IllegalStateException("PlaceCategoryPrefs 未初始化"))
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)

    private fun read(): List<PlaceType> {
        val raw = runCatching { prefs().getString(KEY_PINNED, null) }.getOrNull()
        if (raw.isNullOrBlank()) return PlaceType.pinnedDefault
        val list = raw.split(",")
            .mapNotNull { token -> PlaceType.entries.firstOrNull { it.raw == token.trim() } }
            // 按 id 去重，避免历史脏数据出现重复项
            .distinctBy { it.raw }
        return if (list.isEmpty()) PlaceType.pinnedDefault else list
    }

    private fun write(list: List<PlaceType>) {
        val normalized = list.distinctBy { it.raw }.ifEmpty { PlaceType.pinnedDefault }
        _pinned.value = normalized
        runCatching { prefs().edit().putString(KEY_PINNED, normalized.joinToString(",") { it.raw }).apply() }
    }

    fun isPinned(type: PlaceType): Boolean = _pinned.value.any { it == type }

    /** 勾选 / 取消勾选。至少保留 1 项，避免第一层菜单空掉。 */
    fun toggle(type: PlaceType) {
        val current = _pinned.value
        val next = if (current.any { it == type }) {
            if (current.size <= 1) return
            current.filterNot { it == type }
        } else {
            current + type
        }
        write(next)
    }

    fun move(from: Int, to: Int) {
        val current = _pinned.value.toMutableList()
        if (from !in current.indices || to !in current.indices) return
        val item = current.removeAt(from)
        current.add(to, item)
        write(current)
    }

    fun resetToDefault() = write(PlaceType.pinnedDefault)

    /** 未置顶的类型，供「更多类型」分组展示 */
    fun unpinned(): List<PlaceType> = PlaceType.entries.filterNot { isPinned(it) }
}

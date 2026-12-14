package com.onehome.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class LayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("one_home", Context.MODE_PRIVATE)

    fun load(apps: List<LaunchApp>): HomeLayout {
        val raw = prefs.getString(KEY_LAYOUT, null) ?: return seed(apps)
        return try {
            decode(JSONObject(raw), apps)
        } catch (_: Exception) {
            seed(apps)
        }
    }

    fun save(layout: HomeLayout) {
        prefs.edit().putString(KEY_LAYOUT, encode(layout).toString()).apply()
    }

    fun recentKeys(): List<String> {
        val raw = prefs.getString(KEY_RECENT, "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun rememberLaunch(key: String) {
        val next = (listOf(key) + recentKeys().filter { it != key }).take(8)
        prefs.edit().putString(KEY_RECENT, next.joinToString(",")).apply()
    }

    private fun seed(apps: List<LaunchApp>): HomeLayout {
        val byPackage = apps.groupBy { it.packageName }
        fun pick(vararg packages: String): LaunchApp? =
            packages.firstNotNullOfOrNull { pkg -> byPackage[pkg]?.firstOrNull() }

        val dockApps = listOfNotNull(
            pick("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer"),
            pick("com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms"),
            pick("com.android.chrome", "com.sec.android.app.sbrowser", "com.android.browser"),
            pick("com.sec.android.app.camera", "com.android.camera", "com.google.android.GoogleCamera"),
        ).toMutableList()
        val used = dockApps.map { it.key }.toMutableSet()
        for (app in apps) {
            if (dockApps.size >= 4) break
            if (used.add(app.key)) dockApps.add(app)
        }
        while (dockApps.size < 4) dockApps.add(apps.firstOrNull() ?: break)

        val preferred = listOfNotNull(
            pick("com.android.settings"),
            pick("com.sec.android.gallery3d", "com.google.android.apps.photos"),
            pick("com.samsung.android.calendar", "com.google.android.calendar"),
            pick("com.sec.android.app.clockpackage", "com.google.android.deskclock"),
            pick("com.sec.android.app.myfiles", "com.google.android.documentsui"),
            pick("com.samsung.android.app.notes", "com.google.android.keep"),
            pick("com.android.vending"),
            pick("com.sec.android.app.popupcalculator", "com.google.android.calculator"),
            pick("com.samsung.android.app.contacts", "com.google.android.contacts", "com.android.contacts"),
            pick("com.samsung.android.lool"),
        )
        val home = mutableListOf<LaunchApp>()
        for (app in preferred + apps) {
            if (home.size >= 12) break
            if (app.key in used) continue
            used.add(app.key)
            home.add(app)
        }

        val page = MutableList<HomeCell?>(PAGE_SIZE) { null }
        home.forEachIndexed { index, app -> page[index] = HomeCell.App(app) }
        val dock = MutableList<LaunchApp?>(4) { index -> dockApps.getOrNull(index) }
        return HomeLayout(dock, mutableListOf(page))
    }

    private fun encode(layout: HomeLayout): JSONObject {
        val dock = JSONArray()
        layout.dock.forEach { dock.put(it?.key ?: JSONObject.NULL) }
        val pages = JSONArray()
        layout.pages.forEach { page ->
            val cells = JSONArray()
            page.forEach { cell -> cells.put(encodeCell(cell)) }
            pages.put(cells)
        }
        return JSONObject().put("dock", dock).put("pages", pages)
    }

    private fun encodeCell(cell: HomeCell?): Any {
        return when (cell) {
            null -> JSONObject.NULL
            is HomeCell.App -> JSONObject().put("type", "app").put("key", cell.app.key)
            is HomeCell.Folder -> JSONObject()
                .put("type", "folder")
                .put("name", cell.name)
                .put("apps", JSONArray(cell.apps.map { it.key }))
        }
    }

    private fun decode(json: JSONObject, apps: List<LaunchApp>): HomeLayout {
        val index = apps.associateBy { it.key }
        val dockJson = json.getJSONArray("dock")
        val dock = MutableList<LaunchApp?>(4) { i ->
            if (i >= dockJson.length() || dockJson.isNull(i)) null
            else index[dockJson.getString(i)]
        }
        val pagesJson = json.getJSONArray("pages")
        val pages = mutableListOf<MutableList<HomeCell?>>()
        for (p in 0 until pagesJson.length()) {
            val cellsJson = pagesJson.getJSONArray(p)
            val page = MutableList<HomeCell?>(PAGE_SIZE) { null }
            for (i in 0 until minOf(PAGE_SIZE, cellsJson.length())) {
                page[i] = decodeCell(cellsJson.opt(i), index)
            }
            pages.add(page)
        }
        if (pages.isEmpty()) pages.add(MutableList(PAGE_SIZE) { null })
        return HomeLayout(dock, pages)
    }

    private fun decodeCell(raw: Any?, index: Map<String, LaunchApp>): HomeCell? {
        if (raw == null || raw == JSONObject.NULL) return null
        val obj = raw as? JSONObject ?: return null
        return when (obj.optString("type")) {
            "app" -> index[obj.optString("key")]?.let { HomeCell.App(it) }
            "folder" -> {
                val keys = obj.optJSONArray("apps") ?: JSONArray()
                val members = mutableListOf<LaunchApp>()
                for (i in 0 until keys.length()) {
                    index[keys.optString(i)]?.let { members.add(it) }
                }
                when {
                    members.isEmpty() -> null
                    members.size == 1 -> HomeCell.App(members.first())
                    else -> HomeCell.Folder(obj.optString("name", "Folder"), members)
                }
            }
            else -> null
        }
    }

    companion object {
        const val PAGE_SIZE = 24
        private const val KEY_LAYOUT = "layout"
        private const val KEY_RECENT = "recent"
    }
}

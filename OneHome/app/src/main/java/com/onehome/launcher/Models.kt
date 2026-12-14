package com.onehome.launcher

data class LaunchApp(
    val packageName: String,
    val className: String,
    val label: String,
) {
    val key: String get() = "$packageName|$className"
}

sealed class HomeCell {
    data class App(val app: LaunchApp) : HomeCell()
    data class Folder(var name: String, val apps: MutableList<LaunchApp>) : HomeCell()
}

data class HomeLayout(
    val dock: MutableList<LaunchApp?>,
    val pages: MutableList<MutableList<HomeCell?>>,
)

package com.onehome.launcher

import android.app.role.RoleManager
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.onehome.launcher.databinding.ActivityMainBinding
import com.onehome.launcher.databinding.ItemAppRowBinding
import com.onehome.launcher.databinding.ItemHomeCellBinding
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var catalog: AppCatalog
    private lateinit var store: LayoutStore

    private var apps: List<LaunchApp> = emptyList()
    private lateinit var layout: HomeLayout
    private var editing = false
    private var openFolder: Pair<Int, Int>? = null

    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            bindClock()
            clockHandler.postDelayed(this, 15_000)
        }
    }

    private val pageAdapter = HomePagerAdapter()
    private val drawerAdapter = AppRowAdapter(onClick = { launch(it) }, onLong = { app, view -> drawerMenu(app, view) })
    private val finderAdapter = AppRowAdapter(onClick = { launch(it) }, onLong = { app, _ -> launch(app) })

    private var drag: DragSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        catalog = AppCatalog(this)
        store = LayoutStore(this)
        apps = catalog.load()
        layout = store.load(apps)

        applyInsets()
        bindWallpaper()
        bindClock()
        setupPager()
        setupDrawer()
        setupFinder()
        setupGestures()
        setupChromeActions()
        refreshDefaultBanner()
        renderAll()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!closeTopLayer()) {
                    // Stay on the home surface.
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        apps = catalog.load()
        layout = store.load(apps)
        refreshDefaultBanner()
        renderAll()
        clockHandler.removeCallbacks(clockTick)
        clockHandler.post(clockTick)
    }

    override fun onPause() {
        clockHandler.removeCallbacks(clockTick)
        store.save(layout)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        closeTopLayer()
        if (editing) exitEdit()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (drag != null) {
            handleDragTouch(ev)
            return true
        }
        gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private lateinit var gestureDetector: GestureDetector

    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float,
            ): Boolean {
                if (editing || overlayOpen()) return false
                if (abs(velocityY) < abs(velocityX) || abs(velocityY) < 1400f) return false
                if (velocityY < 0) openDrawer() else openFinder()
                return true
            }
        })
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            binding.homeChrome.setPadding(dp(12), bars.top + dp(4), dp(12), bars.bottom)
            binding.drawer.setPadding(0, bars.top, 0, bars.bottom)
            binding.finder.setPadding(0, bars.top, 0, bars.bottom)
            binding.editSheet.setPadding(dp(16), dp(16), dp(16), bars.bottom + dp(12))
            insets
        }
    }

    private fun bindWallpaper() {
        val drawable: Drawable? = try {
            android.app.WallpaperManager.getInstance(this).drawable
        } catch (_: Exception) {
            null
        }
        if (drawable != null) binding.wallpaper.setImageDrawable(drawable)
        else binding.wallpaper.setImageResource(R.drawable.fallback_wallpaper)
    }

    private fun bindClock() {
        val now = LocalDateTime.now()
        binding.clockTime.text = now.format(DateTimeFormatter.ofPattern("H:mm"))
        binding.clockDate.text = now.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }

    private fun setupPager() {
        binding.pager.adapter = pageAdapter
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                renderDots()
            }
        })
    }

    private fun setupDrawer() {
        binding.drawerList.layoutManager = LinearLayoutManager(this)
        binding.drawerList.adapter = drawerAdapter
        binding.drawerSearch.doAfterTextChanged { text ->
            drawerAdapter.submit(filtered(text?.toString().orEmpty()))
        }
    }

    private fun setupFinder() {
        binding.finderList.layoutManager = LinearLayoutManager(this)
        binding.finderList.adapter = finderAdapter
        binding.finderSearch.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            finderAdapter.submit(if (query.isBlank()) emptyList() else filtered(query))
        }
    }

    private fun setupChromeActions() {
        binding.setDefault.setOnClickListener { requestHomeRole() }
        binding.editDone.setOnClickListener { exitEdit() }
        binding.addPage.setOnClickListener {
            layout.pages.add(MutableList(LayoutStore.PAGE_SIZE) { null })
            persist()
            renderAll()
            binding.pager.setCurrentItem(layout.pages.lastIndex, true)
        }
        binding.folderOverlay.setOnClickListener { closeFolder() }
        binding.folderPanel.setOnClickListener { /* keep open */ }
        binding.folderName.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveFolderName()
        }
        binding.clockBlock.setOnLongClickListener {
            enterEdit()
            true
        }
    }

    private fun refreshDefaultBanner() {
        val roles = getSystemService(RoleManager::class.java)
        val held = roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true && roles.isRoleHeld(RoleManager.ROLE_HOME)
        binding.defaultBanner.visibility = if (held) View.GONE else View.VISIBLE
    }

    private fun requestHomeRole() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
            startActivity(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } else {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }

    private fun renderAll() {
        pageAdapter.notifyDataSetChanged()
        renderDock()
        renderDots()
        renderSuggested()
        drawerAdapter.submit(filtered(binding.drawerSearch.text?.toString().orEmpty()))
        openFolder?.let { showFolder(it.first, it.second) }
    }

    private fun renderDock() {
        binding.dock.removeAllViews()
        layout.dock.forEachIndexed { index, app ->
            val cell = ItemHomeCellBinding.inflate(layoutInflater, binding.dock, false)
            cell.root.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (app == null) {
                cell.icon.setImageDrawable(null)
                cell.label.text = ""
            } else {
                cell.icon.setImageDrawable(catalog.icon(app))
                cell.label.text = app.label
                cell.root.setOnClickListener {
                    if (editing) return@setOnClickListener
                    launch(app)
                }
                cell.root.setOnLongClickListener { view ->
                    if (editing) startDockDrag(index, app, view)
                    else showAppMenu(app, view, dockIndex = index)
                    true
                }
            }
            binding.dock.addView(cell.root)
        }
    }

    private fun renderDots() {
        binding.dots.removeAllViews()
        val current = binding.pager.currentItem
        layout.pages.indices.forEach { index ->
            val dot = View(this)
            val size = dp(7)
            val params = LinearLayout.LayoutParams(size, size)
            params.marginStart = dp(3)
            params.marginEnd = dp(3)
            dot.layoutParams = params
            dot.setBackgroundResource(if (index == current) R.drawable.dot_on else R.drawable.dot_off)
            binding.dots.addView(dot)
        }
    }

    private fun renderSuggested() {
        binding.suggestedRow.removeAllViews()
        val recent = store.recentKeys().mapNotNull { key -> apps.firstOrNull { it.key == key } }
        val picks = (recent + apps).distinctBy { it.key }.take(4)
        picks.forEach { app ->
            val cell = ItemHomeCellBinding.inflate(layoutInflater, binding.suggestedRow, false)
            cell.root.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            cell.icon.setImageDrawable(catalog.icon(app))
            cell.label.text = app.label
            cell.root.setOnClickListener { launch(app) }
            binding.suggestedRow.addView(cell.root)
        }
    }

    private fun bindPage(grid: GridLayout, pageIndex: Int) {
        grid.removeAllViews()
        val page = layout.pages.getOrNull(pageIndex) ?: return
        for (index in 0 until LayoutStore.PAGE_SIZE) {
            val cell = ItemHomeCellBinding.inflate(layoutInflater, grid, false)
            val params = GridLayout.LayoutParams(
                GridLayout.spec(index / 4, 1f),
                GridLayout.spec(index % 4, 1f),
            )
            params.width = 0
            params.height = 0
            params.setGravity(Gravity.FILL)
            cell.root.layoutParams = params
            cell.root.tag = index
            val item = page[index]
            when (item) {
                null -> {
                    cell.icon.visibility = View.INVISIBLE
                    cell.label.text = ""
                    cell.root.setOnLongClickListener {
                        enterEdit()
                        true
                    }
                }
                is HomeCell.App -> {
                    cell.icon.visibility = View.VISIBLE
                    cell.icon.setImageDrawable(catalog.icon(item.app))
                    cell.label.text = item.app.label
                    cell.root.setOnClickListener {
                        if (!editing) launch(item.app)
                    }
                    cell.root.setOnLongClickListener { view ->
                        if (editing) startPageDrag(pageIndex, index, item, view)
                        else showAppMenu(item.app, view, pageIndex, index)
                        true
                    }
                }
                is HomeCell.Folder -> {
                    cell.icon.visibility = View.VISIBLE
                    cell.icon.setImageDrawable(catalog.icon(item.apps.first()))
                    cell.label.text = item.name
                    cell.root.setOnClickListener { showFolder(pageIndex, index) }
                    cell.root.setOnLongClickListener { view ->
                        if (editing) startPageDrag(pageIndex, index, item, view)
                        else showFolder(pageIndex, index)
                        true
                    }
                }
            }
            grid.addView(cell.root)
        }
    }

    private fun showAppMenu(app: LaunchApp, anchor: View, page: Int? = null, index: Int? = null, dockIndex: Int? = null) {
        PopupMenu(this, anchor).apply {
            menu.add(getString(R.string.open_app))
            menu.add(getString(R.string.app_info))
            menu.add(getString(R.string.remove_home))
            setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    getString(R.string.open_app) -> launch(app)
                    getString(R.string.app_info) -> openInfo(app)
                    getString(R.string.remove_home) -> {
                        if (dockIndex != null) layout.dock[dockIndex] = null
                        if (page != null && index != null) layout.pages[page][index] = null
                        persist()
                        renderAll()
                    }
                }
                true
            }
            show()
        }
    }

    private fun drawerMenu(app: LaunchApp, anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(getString(R.string.open_app))
            menu.add(getString(R.string.add_home))
            menu.add(getString(R.string.app_info))
            setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    getString(R.string.open_app) -> launch(app)
                    getString(R.string.add_home) -> addToHome(app)
                    getString(R.string.app_info) -> openInfo(app)
                }
                true
            }
            show()
        }
    }

    private fun addToHome(app: LaunchApp) {
        val pageIndex = binding.pager.currentItem.coerceIn(0, layout.pages.lastIndex)
        val page = layout.pages[pageIndex]
        val slot = page.indexOfFirst { it == null }
        if (slot >= 0) {
            page[slot] = HomeCell.App(app)
        } else {
            val fresh = MutableList<HomeCell?>(LayoutStore.PAGE_SIZE) { null }
            fresh[0] = HomeCell.App(app)
            layout.pages.add(fresh)
        }
        persist()
        closeDrawer()
        renderAll()
    }

    private fun launch(app: LaunchApp) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = android.content.ComponentName(app.packageName, app.className)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        try {
            startActivity(intent)
            store.rememberLaunch(app.key)
            closeTopLayer()
        } catch (_: Exception) {
            // App disappeared between catalog load and tap.
        }
    }

    private fun openInfo(app: LaunchApp) {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)),
        )
    }

    private fun enterEdit() {
        editing = true
        binding.editSheet.visibility = View.VISIBLE
        binding.swipeHint.visibility = View.INVISIBLE
    }

    private fun exitEdit() {
        editing = false
        binding.editSheet.visibility = View.GONE
        binding.swipeHint.visibility = View.VISIBLE
        persist()
    }

    private fun openDrawer() {
        binding.drawer.visibility = View.VISIBLE
        binding.drawerSearch.setText("")
        drawerAdapter.submit(apps)
        renderSuggested()
    }

    private fun closeDrawer() {
        binding.drawer.visibility = View.GONE
        hideKeyboard(binding.drawerSearch)
    }

    private fun openFinder() {
        binding.finder.visibility = View.VISIBLE
        binding.finderSearch.setText("")
        finderAdapter.submit(emptyList())
        binding.finderSearch.requestFocus()
        binding.finderSearch.post {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(binding.finderSearch, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun closeFinder() {
        binding.finder.visibility = View.GONE
        hideKeyboard(binding.finderSearch)
    }

    private fun showFolder(page: Int, index: Int) {
        val folder = layout.pages.getOrNull(page)?.getOrNull(index) as? HomeCell.Folder ?: return
        openFolder = page to index
        binding.folderOverlay.visibility = View.VISIBLE
        binding.folderName.setText(folder.name)
        binding.folderGrid.removeAllViews()
        folder.apps.forEach { app ->
            val cell = ItemHomeCellBinding.inflate(layoutInflater, binding.folderGrid, false)
            cell.icon.setImageDrawable(catalog.icon(app))
            cell.label.text = app.label
            cell.root.setOnClickListener {
                if (!editing) {
                    closeFolder()
                    launch(app)
                }
            }
            cell.root.setOnLongClickListener {
                folder.apps.remove(app)
                if (folder.apps.size <= 1) {
                    layout.pages[page][index] = folder.apps.firstOrNull()?.let { HomeCell.App(it) }
                    closeFolder()
                } else {
                    showFolder(page, index)
                }
                persist()
                renderAll()
                true
            }
            binding.folderGrid.addView(cell.root)
        }
    }

    private fun saveFolderName() {
        val target = openFolder ?: return
        val folder = layout.pages.getOrNull(target.first)?.getOrNull(target.second) as? HomeCell.Folder ?: return
        val name = binding.folderName.text?.toString()?.trim().orEmpty()
        folder.name = name.ifEmpty { getString(R.string.folder_default) }
        persist()
        pageAdapter.notifyDataSetChanged()
    }

    private fun closeFolder() {
        if (binding.folderOverlay.visibility == View.VISIBLE) saveFolderName()
        openFolder = null
        binding.folderOverlay.visibility = View.GONE
        hideKeyboard(binding.folderName)
    }

    private fun overlayOpen(): Boolean {
        return binding.drawer.visibility == View.VISIBLE ||
            binding.finder.visibility == View.VISIBLE ||
            binding.folderOverlay.visibility == View.VISIBLE
    }

    private fun closeTopLayer(): Boolean {
        return when {
            binding.folderOverlay.visibility == View.VISIBLE -> {
                closeFolder(); true
            }
            binding.finder.visibility == View.VISIBLE -> {
                closeFinder(); true
            }
            binding.drawer.visibility == View.VISIBLE -> {
                closeDrawer(); true
            }
            editing -> {
                exitEdit(); true
            }
            else -> false
        }
    }

    private fun filtered(query: String): List<LaunchApp> {
        val q = query.trim()
        if (q.isEmpty()) return apps
        return apps.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    private fun persist() {
        store.save(layout)
    }

    private fun startPageDrag(page: Int, index: Int, item: HomeCell, source: View) {
        beginDrag(DragSession(item, page, index, dockIndex = null, ghost = makeGhost(item, source)))
    }

    private fun startDockDrag(index: Int, app: LaunchApp, source: View) {
        beginDrag(DragSession(HomeCell.App(app), page = null, index = null, dockIndex = index, ghost = makeGhost(HomeCell.App(app), source)))
    }

    private fun beginDrag(session: DragSession) {
        drag = session
        binding.root.addView(session.ghost)
        binding.pager.isUserInputEnabled = false
        binding.editSheet.visibility = View.VISIBLE
        binding.swipeHint.text = "Drop on the sheet to remove"
    }

    private fun makeGhost(item: HomeCell, source: View): ImageView {
        val icon = when (item) {
            is HomeCell.App -> catalog.icon(item.app)
            is HomeCell.Folder -> catalog.icon(item.apps.first())
        }
        val ghost = ImageView(this)
        val size = dp(56)
        ghost.layoutParams = FrameLayout.LayoutParams(size, size)
        ghost.setImageDrawable(icon)
        val loc = IntArray(2)
        source.getLocationOnScreen(loc)
        val rootLoc = IntArray(2)
        binding.root.getLocationOnScreen(rootLoc)
        ghost.translationX = (loc[0] - rootLoc[0]).toFloat()
        ghost.translationY = (loc[1] - rootLoc[1]).toFloat()
        ghost.elevation = dp(8).toFloat()
        return ghost
    }

    private fun handleDragTouch(ev: MotionEvent) {
        val session = drag ?: return
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                session.ghost.translationX = ev.x - session.ghost.width / 2f
                session.ghost.translationY = ev.y - session.ghost.height / 2f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishDrag(ev.rawX, ev.rawY)
        }
    }

    private fun finishDrag(rawX: Float, rawY: Float) {
        val session = drag ?: return
        binding.root.removeView(session.ghost)
        drag = null
        binding.pager.isUserInputEnabled = true
        binding.swipeHint.text = getString(R.string.swipe_hint)

        if (hit(binding.editSheet, rawX, rawY)) {
            clearSource(session)
            persist()
            renderAll()
            return
        }

        val dockIndex = dockIndexAt(rawX, rawY)
        if (dockIndex != null && session.item is HomeCell.App) {
            placeOnDock(session, dockIndex)
            persist()
            renderAll()
            return
        }

        val target = pageCellAt(rawX, rawY)
        if (target != null) {
            placeOnPage(session, target.first, target.second)
            persist()
            renderAll()
        }
    }

    private fun clearSource(session: DragSession) {
        if (session.dockIndex != null) layout.dock[session.dockIndex] = null
        if (session.page != null && session.index != null) layout.pages[session.page][session.index] = null
    }

    private fun placeOnDock(session: DragSession, dockIndex: Int) {
        val moving = session.item as HomeCell.App
        val displaced = layout.dock[dockIndex]
        clearSource(session)
        layout.dock[dockIndex] = moving.app
        if (displaced != null) {
            if (session.dockIndex != null) layout.dock[session.dockIndex] = displaced
            else if (session.page != null && session.index != null) {
                layout.pages[session.page][session.index] = HomeCell.App(displaced)
            }
        }
    }

    private fun placeOnPage(session: DragSession, page: Int, index: Int) {
        if (session.page == page && session.index == index) return
        val target = layout.pages[page][index]
        val moving = session.item
        when {
            target == null -> {
                clearSource(session)
                layout.pages[page][index] = moving
            }
            target is HomeCell.App && moving is HomeCell.App -> {
                clearSource(session)
                layout.pages[page][index] = HomeCell.Folder(
                    getString(R.string.folder_default),
                    mutableListOf(target.app, moving.app),
                )
            }
            target is HomeCell.Folder && moving is HomeCell.App -> {
                clearSource(session)
                if (target.apps.none { it.key == moving.app.key }) target.apps.add(moving.app)
                layout.pages[page][index] = target
            }
            else -> {
                clearSource(session)
                layout.pages[page][index] = moving
                if (session.page != null && session.index != null) {
                    layout.pages[session.page][session.index] = target
                }
            }
        }
    }

    private fun pageCellAt(rawX: Float, rawY: Float): Pair<Int, Int>? {
        val page = binding.pager.currentItem
        val recycler = binding.pager.getChildAt(0) as? RecyclerView ?: return null
        val holder = recycler.findViewHolderForAdapterPosition(page) ?: return null
        val grid = holder.itemView.findViewById<GridLayout>(R.id.grid) ?: return null
        for (i in 0 until grid.childCount) {
            val child = grid.getChildAt(i)
            if (hit(child, rawX, rawY)) return page to i
        }
        return null
    }

    private fun dockIndexAt(rawX: Float, rawY: Float): Int? {
        if (!hit(binding.dock, rawX, rawY)) return null
        for (i in 0 until binding.dock.childCount) {
            if (hit(binding.dock.getChildAt(i), rawX, rawY)) return i
        }
        return null
    }

    private fun hit(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + view.width && rawY >= loc[1] && rawY <= loc[1] + view.height
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class DragSession(
        val item: HomeCell,
        val page: Int?,
        val index: Int?,
        val dockIndex: Int?,
        val ghost: ImageView,
    )

    private inner class HomePagerAdapter : RecyclerView.Adapter<HomePagerAdapter.Holder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val grid = layoutInflater.inflate(R.layout.page_home, parent, false) as GridLayout
            grid.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            return Holder(grid)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            bindPage(holder.grid, position)
        }

        override fun getItemCount(): Int = layout.pages.size

        inner class Holder(val grid: GridLayout) : RecyclerView.ViewHolder(grid)
    }

    private inner class AppRowAdapter(
        val onClick: (LaunchApp) -> Unit,
        val onLong: (LaunchApp, View) -> Unit,
    ) : RecyclerView.Adapter<AppRowAdapter.Holder>() {
        private var rows: List<LaunchApp> = emptyList()

        fun submit(next: List<LaunchApp>) {
            rows = next
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = ItemAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(row)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = rows[position]
            holder.binding.icon.setImageDrawable(catalog.icon(app))
            holder.binding.label.text = app.label
            val letter = app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "#"
            val previous = rows.getOrNull(position - 1)?.label?.firstOrNull()?.uppercaseChar()?.toString()
            holder.binding.section.visibility = if (letter != previous) View.VISIBLE else View.GONE
            holder.binding.section.text = letter
            holder.binding.root.setOnClickListener { onClick(app) }
            holder.binding.root.setOnLongClickListener {
                onLong(app, it)
                true
            }
        }

        override fun getItemCount(): Int = rows.size

        inner class Holder(val binding: ItemAppRowBinding) : RecyclerView.ViewHolder(binding.root)
    }
}

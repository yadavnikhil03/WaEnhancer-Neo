package com.wmods.wppenhacer.activities

import com.wmods.wppenhacer.xposed.core.FeatureLoader
import androidx.fragment.app.FragmentManager
import androidx.activity.OnBackPressedCallback
import android.widget.Toast
import android.content.SharedPreferences
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextPaint
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.descendants
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import com.waseemsabir.betterypermissionhelper.BatteryPermissionHelper
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.base.BaseActivity
import com.wmods.wppenhacer.adapter.MainPagerAdapter
import com.wmods.wppenhacer.databinding.ActivityMainBinding
import com.wmods.wppenhacer.ui.fragments.GeneralFragment
import com.wmods.wppenhacer.ui.fragments.HomeFragment
import com.wmods.wppenhacer.ui.fragments.base.BasePreferenceFragment
import com.wmods.wppenhacer.ui.widget.DotGridDrawable
import com.wmods.wppenhacer.ui.widget.PillNavigationView
import com.wmods.wppenhacer.ui.widget.riseIn
import com.wmods.wppenhacer.utils.FilePicker
import android.view.ViewGroup.MarginLayoutParams
import java.io.File
import kotlin.math.max

class MainActivity : BaseActivity() {
    private lateinit var binding: ActivityMainBinding
    private val batteryPermissionHelper = BatteryPermissionHelper.getInstance()
    private lateinit var pagerAdapter: MainPagerAdapter
    private lateinit var prefs: SharedPreferences
    private val recordingTabListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_CALL_RECORDING) updateRecordingsTab()
        }
    private var pendingScrollToPreference: String? = null
    private var pendingScrollToFragment = -1
    private var pendingParentKey: String? = null
    private var titleAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        App.changeLanguage(this)
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.appBarLayout.background = DotGridDrawable(this)
        drawBehindSystemBars()

        pagerAdapter = MainPagerAdapter(this)
        binding.viewPager.adapter = pagerAdapter

        binding.navView.setItems(TABS)
        binding.navView.backdrop = binding.pages
        // The pages move with the header, so the glass has to pick up their new place.
        binding.appBarLayout.addOnOffsetChangedListener { _, _ -> binding.navView.invalidate() }
        prefs = PreferenceManager.getDefaultSharedPreferences(this)
        prefs.registerOnSharedPreferenceChangeListener(recordingTabListener)
        updateRecordingsTab()

        binding.navView.onItemSelected = { position ->
            binding.viewPager.setCurrentItem(position, false)
            binding.viewPager.riseIn(distanceDp = 12)
        }
        binding.navView.onItemReselected = {
            if (!popSubScreen()) scrollToTop()
        }

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentResumed(fm: FragmentManager, f: Fragment) = updateToolbar()
            }, true
        )
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (popSubScreen()) return
                if (binding.viewPager.currentItem != 0) {
                    binding.viewPager.setCurrentItem(0, false)
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                binding.navView.select(position)
                // A list that was left scrolled keeps the small title, so it stays where it was.
                binding.appBarLayout.setExpanded(currentList()?.canScrollVertically(-1) != true)

                updateToolbar()
                if (pendingScrollToFragment == position) runPendingScroll()
            }

            override fun onPageScrolled(position: Int, offset: Float, offsetPixels: Int) {
                if (binding.viewPager.scrollState != ViewPager2.SCROLL_STATE_IDLE) {
                    binding.navView.follow(position, offset)
                }
            }

            override fun onPageScrollStateChanged(state: Int) {
                if (state == ViewPager2.SCROLL_STATE_IDLE) binding.navView.stopFollowing()
            }
        })

        createMainDir()
        FilePicker.registerFilePicker(this)
        handleIncomingIntent(intent)
    }

    private fun updateRecordingsTab() {
        val enabled = prefs.getBoolean(KEY_CALL_RECORDING, false)
        binding.navView.setItemVisible(TABS.lastIndex, enabled)
        pagerAdapter.setRecordingEnabled(enabled)
    }

    /** The header and the lists reach the screen edges, the controls stay clear of the bars. */
    private fun drawBehindSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val fadeHeight = binding.navFade.layoutParams.height
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.appBarLayout.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            binding.viewPager.updatePadding(left = bars.left, right = bars.right)
            binding.navView.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = max(bars.bottom, resources.getDimensionPixelSize(R.dimen.tab_bar_margin))
            }
            binding.navFade.updateLayoutParams { height = fadeHeight + bars.bottom }
            insets
        }
    }

    private fun currentFragment(): Fragment? =
        supportFragmentManager.findFragmentByTag("f${binding.viewPager.currentItem}")

    /** The scrolling view of the screen that is open in the current tab. */
    private fun currentList(): View? {
        val fragment = currentFragment()?.takeIf { it.isAdded } ?: return null
        val screen = fragment.childFragmentManager.findFragmentById(R.id.frag_container) ?: fragment
        val root = screen.view ?: return null
        if (root is NestedScrollView || root is RecyclerView) return root
        return (root as? ViewGroup)?.descendants?.firstOrNull { it is RecyclerView }
    }

    private fun scrollToTop() {
        when (val list = currentList()) {
            is NestedScrollView -> list.smoothScrollTo(0, 0)
            is RecyclerView -> {
                // From far down, start close to the top so the animation stays short.
                val manager = list.layoutManager as? LinearLayoutManager
                if (manager != null && manager.findFirstVisibleItemPosition() > MAX_ANIMATED_ROWS) {
                    list.scrollToPosition(MAX_ANIMATED_ROWS)
                }
                list.smoothScrollToPosition(0)
            }
        }
        binding.appBarLayout.setExpanded(true)
    }

    /** Closes the sub-screen open in the current tab. Returns false when there is none. */
    private fun popSubScreen(): Boolean {
        val fragment = currentFragment()?.takeIf { it.isAdded } ?: return false
        val manager = fragment.childFragmentManager
        if (manager.isStateSaved || manager.backStackEntryCount == 0) return false
        manager.popBackStack()
        return true
    }

    private fun updateToolbar() {
        val fragment = currentFragment()?.takeIf { it.isAdded }
        val subScreen = fragment?.childFragmentManager
            ?.takeIf { it.backStackEntryCount > 0 }
            ?.findFragmentById(R.id.frag_container)
        val position = binding.viewPager.currentItem
        supportActionBar?.setDisplayHomeAsUpEnabled(subScreen != null)
        showTitle(
            when {
                subScreen is GeneralFragment.HomeScreenGeneralPreference -> getString(R.string.home_screen)
                subScreen is GeneralFragment.ConversationGeneralPreference -> getString(R.string.conversation)
                position == 0 -> getString(R.string.app_name)
                else -> getString(TABS[position].title)
            }
        )
    }

    private fun showTitle(title: String) {
        val header = binding.collapsingToolbar
        if (header.title == title) return
        val animate = header.title != null
        header.setExpandedTitleTextSize(titleSize(title))
        header.title = title
        titleAnimator?.cancel()
        if (!animate) return
        val color = MaterialColors.getColor(header, R.attr.colorOnSurface)
        titleAnimator = ValueAnimator.ofInt(0, 255).apply {
            duration = 200
            addUpdateListener {
                val faded = ColorUtils.setAlphaComponent(color, it.animatedValue as Int)
                header.setExpandedTitleTextColor(ColorStateList.valueOf(faded))
                header.setCollapsedTitleTextColor(faded)
            }
            start()
        }
    }

    /** The large title has one line, so long names get a smaller size instead of being cut off. */
    private fun titleSize(title: String): Float {
        val paint = TextPaint().apply {
            textSize = resources.getDimension(R.dimen.large_title_size)
            typeface = ResourcesCompat.getFont(this@MainActivity, R.font.neo_bold)
        }
        val margins = 2 * binding.collapsingToolbar.expandedTitleMarginStart
        val space = resources.displayMetrics.widthPixels - margins
        return paint.textSize * (space / paint.measureText(title)).coerceAtMost(1f)
    }

    private fun runPendingScroll() {
        val scrollKey = pendingScrollToPreference ?: return
        val parentKey = pendingParentKey
        pendingScrollToPreference = null
        pendingScrollToFragment = -1
        pendingParentKey = null
        binding.viewPager.postDelayed({
            scrollToPreferenceInCurrentFragment(scrollKey, parentKey)
        }, 300)
    }

    private fun createMainDir() {
        val nomedia = File(App.waEnhancerFolder, ".nomedia")
        if (nomedia.exists()) nomedia.delete()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        intent ?: return

        val fragmentPosition = intent.getIntExtra("navigate_to_fragment", -1)
        val preferenceKey = intent.getStringExtra("scroll_to_preference")
        val parentKey = intent.getStringExtra("parent_preference")

        if (fragmentPosition >= 0 && preferenceKey != null) {
            pendingScrollToPreference = preferenceKey
            pendingScrollToFragment = fragmentPosition
            pendingParentKey = parentKey
            if (binding.viewPager.currentItem == fragmentPosition) {
                // The page callback does not fire when the tab is already open.
                runPendingScroll()
            } else {
                binding.viewPager.setCurrentItem(fragmentPosition, false)
            }
            intent.removeExtra("navigate_to_fragment")
            intent.removeExtra("scroll_to_preference")
            intent.removeExtra("parent_preference")
        } else if (fragmentPosition >= 0) {
            binding.viewPager.setCurrentItem(fragmentPosition, true)
        }
    }

    private fun scrollToPreferenceInCurrentFragment(preferenceKey: String, parentKey: String?) {
        if (isDestroyed || supportFragmentManager.isStateSaved) return
        when (val fragment = currentFragment()) {
            is HomeFragment -> fragment.scrollToAction(preferenceKey)
            is GeneralFragment -> openSubScreenAndScroll(fragment, parentKey, preferenceKey)
            is BasePreferenceFragment -> fragment.scrollToPreference(preferenceKey)
            else -> Unit
        }
    }

    private fun openSubScreenAndScroll(
        parentFragment: Fragment,
        parentKey: String?,
        preferenceKey: String
    ) {
        val manager = parentFragment.childFragmentManager
        manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)

        val subFragment = when (parentKey) {
            "general_home" -> GeneralFragment.HomeGeneralPreference()
            "homescreen" -> GeneralFragment.HomeScreenGeneralPreference()
            "conversation" -> GeneralFragment.ConversationGeneralPreference()
            else -> null
        }
        if (subFragment != null) {
            manager.beginTransaction()
                .replace(R.id.frag_container, subFragment)
                .addToBackStack(null)
                .commit()
            manager.executePendingTransactions()
        }
        (manager.findFragmentById(R.id.frag_container) as? BasePreferenceFragment)
            ?.scrollToPreference(preferenceKey)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        supportFragmentManager.fragments.forEach {
            it.onActivityResult(
                requestCode,
                resultCode,
                data
            )
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.header_menu, menu)
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            menu.findItem(R.id.batteryoptimization).isVisible = false
        }
        return true
    }

    @SuppressLint("BatteryLife")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_search -> {
                val options = ActivityOptionsCompat.makeCustomAnimation(
                    this,
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
                )
                startActivity(Intent(this, SearchActivity::class.java), options.toBundle())
                return true
            }

            R.id.menu_restart -> {
                App.instance.restartApp(FeatureLoader.PACKAGE_WPP)
                App.instance.restartApp(FeatureLoader.PACKAGE_BUSINESS)
                Toast.makeText(this, R.string.restart_sent, Toast.LENGTH_SHORT).show()
                return true
            }

            R.id.menu_about -> {
                val options = ActivityOptionsCompat.makeCustomAnimation(
                    this,
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
                )
                startActivity(Intent(this, AboutActivity::class.java), options.toBundle())
                return true
            }

            R.id.batteryoptimization -> {
                if (batteryPermissionHelper.isBatterySaverPermissionAvailable(this, true)) {
                    batteryPermissionHelper.getPermission(this, true, true)
                } else {
                    val batteryIntent = Intent().apply {
                        action = Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                        data = Uri.parse("package:$packageName")
                    }
                    @Suppress("DEPRECATION")
                    startActivityForResult(batteryIntent, 0)
                }
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        popSubScreen()
        return true
    }

    override fun onResume() {
        super.onResume()
        invalidateOptionsMenu()
    }

    override fun onDestroy() {
        titleAnimator?.cancel()
        prefs.unregisterOnSharedPreferenceChangeListener(recordingTabListener)
        super.onDestroy()
    }

    private companion object {
        const val KEY_CALL_RECORDING = "call_recording_enable"
        const val MAX_ANIMATED_ROWS = 8

        /** Tabs in pager order. */
        val TABS = listOf(
            PillNavigationView.Item(R.drawable.nav_home_outline, R.drawable.nav_home_filled, R.string.title_home),
            PillNavigationView.Item(R.drawable.nav_general_outline, R.drawable.nav_general_filled, R.string.general),
            PillNavigationView.Item(R.drawable.nav_privacy_outline, R.drawable.nav_privacy_filled, R.string.privacy),
            PillNavigationView.Item(R.drawable.nav_media_outline, R.drawable.nav_media_filled, R.string.media),
            PillNavigationView.Item(R.drawable.nav_customize_outline, R.drawable.nav_customize_filled, R.string.perso),
            PillNavigationView.Item(R.drawable.nav_recordings_outline, R.drawable.nav_recordings_filled, R.string.recordings_manager)
        )
    }
}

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
import android.view.Menu
import android.view.MenuItem
import androidx.core.app.ActivityOptionsCompat
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import androidx.viewpager2.widget.ViewPager2
import com.waseemsabir.betterypermissionhelper.BatteryPermissionHelper
import com.wmods.wppenhacer.App
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.activities.base.BaseActivity
import com.wmods.wppenhacer.adapter.MainPagerAdapter
import com.wmods.wppenhacer.databinding.ActivityMainBinding
import com.wmods.wppenhacer.ui.fragments.GeneralFragment
import com.wmods.wppenhacer.ui.fragments.HomeFragment
import com.wmods.wppenhacer.ui.fragments.base.BasePreferenceFragment
import com.wmods.wppenhacer.utils.FilePicker
import java.io.File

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

    override fun onCreate(savedInstanceState: Bundle?) {
        App.changeLanguage(this)
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        pagerAdapter = MainPagerAdapter(this)
        binding.viewPager.adapter = pagerAdapter

        prefs = PreferenceManager.getDefaultSharedPreferences(this)
        prefs.registerOnSharedPreferenceChangeListener(recordingTabListener)
        updateRecordingsTab()

        binding.navView.setOnItemSelectedListener { item ->
            val position = NAV_ITEMS.indexOf(item.itemId)
            if (position >= 0) binding.viewPager.setCurrentItem(position, false)
            position >= 0
        }
        binding.navView.setOnItemReselectedListener { popSubScreen() }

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
                binding.navView.menu.getItem(position).isChecked = true

                updateToolbar()
                if (pendingScrollToFragment == position) runPendingScroll()
            }
        })

        createMainDir()
        FilePicker.registerFilePicker(this)
        handleIncomingIntent(intent)
    }

    private fun updateRecordingsTab() {
        val enabled = prefs.getBoolean(KEY_CALL_RECORDING, false)
        binding.navView.menu.findItem(R.id.navigation_recordings).isVisible = enabled
        pagerAdapter.setRecordingEnabled(enabled)
    }

    private fun currentFragment(): Fragment? =
        supportFragmentManager.findFragmentByTag("f${binding.viewPager.currentItem}")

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
        supportActionBar?.title = when {
            subScreen is GeneralFragment.HomeScreenGeneralPreference -> getString(R.string.home_screen)
            subScreen is GeneralFragment.ConversationGeneralPreference -> getString(R.string.conversation)
            position == 0 -> getString(R.string.app_name)
            else -> binding.navView.menu.findItem(NAV_ITEMS[position]).title
        }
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
        prefs.unregisterOnSharedPreferenceChangeListener(recordingTabListener)
        super.onDestroy()
    }

    private companion object {
        const val KEY_CALL_RECORDING = "call_recording_enable"

        /** Bottom bar items in pager order. */
        val NAV_ITEMS = listOf(
            R.id.navigation_home,
            R.id.navigation_chat,
            R.id.navigation_privacy,
            R.id.navigation_media,
            R.id.navigation_colors,
            R.id.navigation_recordings
        )
    }
}

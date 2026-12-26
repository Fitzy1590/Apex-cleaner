package com.fitzy.apexcleaner

import android.Manifest
import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.fitzy.apexcleaner.core.NeededPermission
import com.fitzy.apexcleaner.core.HelperState
import com.fitzy.apexcleaner.core.PowerPolicy
import com.fitzy.apexcleaner.core.ShizukuBridge
import com.fitzy.apexcleaner.core.TunerService
import com.fitzy.apexcleaner.ui.MainViewModel
import com.fitzy.apexcleaner.ui.mobile.MobileDashboard
import com.fitzy.apexcleaner.ui.tv.TvDashboard
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val isTv: Boolean
        get() = (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION

    private val helperListener = Shizuku.OnRequestPermissionResultListener { _, _ -> vm.refresh() }
    private val helperBinderListener = Shizuku.OnBinderReceivedListener { vm.refresh() }

    /** Starts the shield and, if it is still not running after a moment (a stop and start crossing), tries once more. */
    private fun startShieldWithRetry() {
        com.fitzy.apexcleaner.net.ApexVpnService.start(this)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!com.fitzy.apexcleaner.net.ShieldStats.running.value && com.fitzy.apexcleaner.net.ShieldStats.failure.value == null &&
                android.net.VpnService.prepare(this) == null) com.fitzy.apexcleaner.net.ApexVpnService.start(this)
        }, 2500)
    }

    override fun onStart() { super.onStart(); PowerPolicy.uiVisible = true }
    override fun onStop() { PowerPolicy.uiVisible = false; super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(helperListener)
        Shizuku.addBinderReceivedListenerSticky(helperBinderListener)
        PowerPolicy.scheduleLightCheck(this)
        if (com.fitzy.apexcleaner.core.AppSettings.nightClean(this)) PowerPolicy.scheduleDeepClean(this)
        com.fitzy.apexcleaner.net.FilterLists.schedule(this)
        val tv = isTv
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            val notifPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { TunerService.start(this); vm.refresh() }
            val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                if (it.resultCode == RESULT_OK) startShieldWithRetry()
            }
            val shield: (Boolean) -> Unit = { on ->
                if (on && com.fitzy.apexcleaner.net.AdBlock.isPaused() && com.fitzy.apexcleaner.net.ShieldStats.running.value) {
                    // Switch shows Off while paused; turning it On ends the pause.
                    com.fitzy.apexcleaner.net.AdBlock.resume(this)
                    com.fitzy.apexcleaner.core.Notifier.refresh(this, force = true)
                } else if (!on) com.fitzy.apexcleaner.net.ApexVpnService.stop(this)
                else android.net.VpnService.prepare(this)?.let { vpnConsent.launch(it) }
                    ?: startShieldWithRetry()
            }
            val grant: (NeededPermission) -> Unit = { p ->
                when (p) {
                    NeededPermission.Notifications ->
                        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    NeededPermission.AllFiles -> openAllFilesAccess()
                    NeededPermission.UsageAccess -> startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }
            LaunchedEffect(Unit) {
                vm.refresh()
                TunerService.start(this@MainActivity)
            }
            if (tv) {
                TvDashboard(state, vm::clean, vm::boost, vm::coolDown, vm::toggleProtected, vm::dismissMessage, grant, ::setUpHelper, shield, vm::setRule, vm::setNightClean, vm::setEncryptedDns, vm::checkUpdate, vm::setLimiter, vm::clearHistory)
            } else {
                MobileDashboard(
                    state, vm::clean, vm::boost, vm::coolDown, vm::toggleProtected,
                    vm::dismissMessage, ::openAllFilesAccess, ::openStorageSettings, grant, ::setUpHelper,
                    vm::setChargeLimit, vm::setFastCharge, shield, vm::updateLists, vm::setRule, vm::clearHistory, vm::setNightClean, vm::setEncryptedDns, vm::setHeat, vm::checkUpdate, vm::setLimiter,
                )
            }
        }
    }

    /** TV remote colour buttons: red = Safe Clean, yellow = 1-Tap Boost (while the app is open). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (isTv && event?.repeatCount == 0) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_PROG_RED -> { vm.clean(); return true }
                android.view.KeyEvent.KEYCODE_PROG_YELLOW -> { vm.boost(); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(helperListener)
        Shizuku.removeBinderReceivedListener(helperBinderListener)
        super.onDestroy()
    }

    /** One button that walks the owner through the optional helper: install, start, then allow. */
    private fun setUpHelper() {
        when (ShizukuBridge.state(this)) {
            HelperState.NotInstalled ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuBridge.HELPER_URL)))
            HelperState.NotRunning ->
                packageManager.getLaunchIntentForPackage(ShizukuBridge.HELPER_PACKAGE)?.let { startActivity(it) }
            HelperState.NeedsPermission -> ShizukuBridge.requestPermission()
            HelperState.Ready -> Unit
        }
    }

    private fun openStorageSettings() {
        startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
    }

    private fun openAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
            )
        }
    }
}

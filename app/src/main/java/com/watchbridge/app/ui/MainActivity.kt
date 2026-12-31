package com.watchbridge.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.watchbridge.app.BuildConfig
import com.watchbridge.app.R
import com.watchbridge.app.data.Prefs
import com.watchbridge.app.data.SupportedApps
import com.watchbridge.app.databinding.ActivityMainBinding
import com.watchbridge.app.notify.WatchNotifier
import com.watchbridge.app.service.WatchBridgeListenerService
import com.watchbridge.app.update.ReleaseInfo
import com.watchbridge.app.update.UpdateChecker

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val rebindCheckRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            if (WatchBridgeListenerService.isListenerEnabled(this) && !WatchBridgeListenerService.isConnected) {
                WatchBridgeListenerService.requestRebindSafe(this)
            }
            refreshStatuses()
        }
    }

    private val prefsChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_LAST_MAPS_DEBUG || key == Prefs.KEY_LAST_OTT_DEBUG) {
            runOnUiThread { updateLastDebugView() }
        }
    }

    private val postNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshStatuses()
            val msg = if (granted) {
                getString(R.string.toast_post_perm_granted)
            } else {
                getString(R.string.toast_post_perm_denied)
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Prevent title and bottom controls from overlapping system bars on Android 15+ edge-to-edge.
        val rootView = binding.root
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(rootView)

        prefs = Prefs(this)
        WatchNotifier.ensureChannels(this)

        setupUi()
        refreshStatuses()
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnChangeListener(prefsChangeListener)
        WatchBridgeListenerService.connectionListener = {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) refreshStatuses()
            }
        }
    }

    override fun onStop() {
        WatchBridgeListenerService.connectionListener = null
        prefs.unregisterOnChangeListener(prefsChangeListener)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        binding.root.removeCallbacks(rebindCheckRunnable)
        if (WatchBridgeListenerService.isListenerEnabled(this) && !WatchBridgeListenerService.isConnected) {
            WatchBridgeListenerService.requestRebindSafe(this)
            binding.root.postDelayed(rebindCheckRunnable, 600L)
            binding.root.postDelayed(rebindCheckRunnable, 2000L)
        }
        refreshStatuses()
    }

    override fun onPause() {
        binding.root.removeCallbacks(rebindCheckRunnable)
        super.onPause()
    }

    private fun setupUi() {
        binding.tvVersion.text = getString(
            R.string.version_format,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE
        )

        // Toggles
        binding.switchMaps.isChecked = prefs.mapsEnabled
        binding.switchMaps.setOnCheckedChangeListener { _, isChecked ->
            prefs.mapsEnabled = isChecked
        }

        binding.switchTextMode.isChecked = prefs.useTextDirections
        binding.switchTextMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.useTextDirections = isChecked
        }

        binding.switchOtt.isChecked = prefs.ottEnabled
        binding.switchOtt.setOnCheckedChangeListener { _, isChecked ->
            prefs.ottEnabled = isChecked
        }

        updateCustomOttSummary()
        binding.btnManageOttApps.setOnClickListener {
            showCustomOttAppPicker()
        }

        binding.btnCheckUpdate.setOnClickListener {
            checkForUpdates()
        }

        // Distance threshold slider
        val initialThreshold = prefs.distanceThresholdMeters
        binding.sliderThreshold.value = initialThreshold.toFloat()
        updateThresholdLabel(initialThreshold)
        binding.sliderThreshold.addOnChangeListener { _, value, fromUser ->
            val meters = value.toInt()
            updateThresholdLabel(meters)
            if (fromUser) {
                prefs.distanceThresholdMeters = meters
            }
        }

        // Permission buttons
        binding.btnNotificationAccess.setOnClickListener {
            openNotificationListenerSettings()
        }
        binding.btnBatteryOptimization.setOnClickListener {
            openBatteryOptimizationSettings()
        }
        binding.btnPostNotificationPermission.setOnClickListener {
            requestPostNotificationsIfNeeded()
        }

        // Test buttons
        binding.btnTestNav.setOnClickListener {
            if (!ensurePostPermissionOrPrompt()) return@setOnClickListener
            val warning = WatchNotifier.diagnosePosting(this, WatchNotifier.CHANNEL_NAV)
            val useText = prefs.useTextDirections
            val sent = WatchNotifier.sendTestNav(this, useText = useText)
            val msg = when {
                !sent -> getString(R.string.toast_send_failed)
                warning != null -> warning
                useText -> getString(R.string.toast_test_nav_text)
                else -> getString(R.string.toast_test_nav_arrow)
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnTestCall.setOnClickListener {
            if (!ensurePostPermissionOrPrompt()) return@setOnClickListener
            val sent = WatchNotifier.sendTestCall(this)
            val msg = if (sent) {
                getString(R.string.toast_test_call)
            } else {
                getString(R.string.toast_send_failed)
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnTestNavDelayed.setOnClickListener {
            if (!ensurePostPermissionOrPrompt()) return@setOnClickListener
            val warning = WatchNotifier.diagnosePosting(this, WatchNotifier.CHANNEL_NAV)
            Toast.makeText(
                this,
                warning ?: getString(R.string.toast_test_delayed_scheduled),
                Toast.LENGTH_LONG
            ).show()
            val appContext = applicationContext
            val useText = prefs.useTextDirections
            Thread {
                try {
                    Thread.sleep(5000L)
                    WatchNotifier.sendTestNav(appContext, useText = useText)
                } catch (_: InterruptedException) {
                }
            }.start()
        }

        binding.btnScanMaps.setOnClickListener {
            if (!WatchBridgeListenerService.isListenerEnabled(this)) {
                Toast.makeText(
                    this,
                    getString(R.string.toast_enable_listener_first),
                    Toast.LENGTH_SHORT
                ).show()
                openNotificationListenerSettings()
                return@setOnClickListener
            }
            if (!WatchBridgeListenerService.isConnected) {
                WatchBridgeListenerService.requestRebindSafe(this)
                Toast.makeText(
                    this,
                    getString(R.string.toast_service_reconnecting),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            val found = WatchBridgeListenerService.triggerActiveMapsScan(forceEmit = true)
            updateLastDebugView()
            val msg = if (found) {
                getString(R.string.toast_scan_found)
            } else {
                getString(R.string.toast_scan_missing)
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateThresholdLabel(meters: Int) {
        binding.tvThresholdLabel.text = getString(R.string.label_threshold, meters)
    }

    private fun refreshStatuses() {
        val listenerEnabled = WatchBridgeListenerService.isListenerEnabled(this)
        val listenerConnected = WatchBridgeListenerService.isConnected
        when {
            listenerEnabled && listenerConnected -> {
                binding.tvListenerStatus.text = getString(R.string.status_listener_on)
                binding.tvListenerStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
                binding.tvListenerStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
            }
            listenerEnabled -> {
                binding.tvListenerStatus.text = getString(R.string.status_listener_connecting)
                binding.tvListenerStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
                binding.tvListenerStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            }
            else -> {
                binding.tvListenerStatus.text = getString(R.string.status_listener_off)
                binding.tvListenerStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
                binding.tvListenerStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            }
        }

        val ignoringBattery = isIgnoringBatteryOptimizations()
        if (ignoringBattery) {
            binding.tvBatteryStatus.text = getString(R.string.status_battery_on)
            binding.tvBatteryStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            binding.tvBatteryStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
        } else {
            binding.tvBatteryStatus.text = getString(R.string.status_battery_off)
            binding.tvBatteryStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
            binding.tvBatteryStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
        }

        val needsPostPermission =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !WatchNotifier.hasPostPermission(this)
        binding.btnPostNotificationPermission.visibility = if (needsPostPermission) View.VISIBLE else View.GONE

        updateLastDebugView()
    }

    private fun updateLastDebugView() {
        val lastDebug = prefs.lastMapsDebug
        val lastOtt = prefs.lastOttDebug
        val blocker = WatchNotifier.diagnosePosting(this, WatchNotifier.CHANNEL_NAV)
        binding.tvLastMapsDebug.text = buildString {
            if (blocker != null) {
                append("⚠ ").append(blocker).append("\n")
            }
            if (lastDebug.isNotBlank()) {
                append(lastDebug)
            } else {
                append(getString(R.string.maps_debug_empty))
            }
            if (lastOtt.isNotBlank()) {
                append("\n\n").append(lastOtt)
            }
        }
    }

    private fun openNotificationListenerSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryOptimizationSettings() {
        try {
            val intent = if (!isIgnoringBatteryOptimizations()) {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
            } else {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun ensurePostPermissionOrPrompt(): Boolean {
        if (WatchNotifier.hasPostPermission(this)) return true
        requestPostNotificationsIfNeeded()
        return false
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            postNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private data class InstalledApp(val label: String, val packageName: String)

    private fun loadSelectableOttApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val pm = packageManager
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = LinkedHashSet<String>()
        val result = ArrayList<InstalledApp>()

        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == packageName) continue
            if (pkg in SupportedApps.GOOGLE_MAPS_PACKAGES) continue
            if (pkg in SupportedApps.OTT_CALL_APPS) continue
            if (!seen.add(pkg)) continue
            val label = try {
                info.loadLabel(pm).toString().trim().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            result.add(InstalledApp(label = label, packageName = pkg))
        }

        // Also keep any previously selected package visible even if launcher query didn't return it.
        for (pkg in prefs.customOttPackages) {
            if (!seen.add(pkg)) continue
            val label = resolveInstalledAppLabel(pkg)
            result.add(InstalledApp(label = label, packageName = pkg))
        }

        return result.sortedBy { it.label.lowercase() }
    }

    private fun resolveInstalledAppLabel(pkg: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString().trim().ifBlank { pkg }
        } catch (_: Exception) {
            pkg
        }
    }

    private fun updateCustomOttSummary() {
        val custom = prefs.customOttPackages
        if (custom.isEmpty()) {
            binding.tvCustomOttSummary.text = getString(R.string.custom_ott_none)
        } else {
            val names = custom.map { resolveInstalledAppLabel(it) }.sortedBy { it.lowercase() }
            binding.tvCustomOttSummary.text =
                getString(R.string.custom_ott_summary, names.size, names.joinToString(", "))
        }
    }

    private fun showCustomOttAppPicker() {
        val apps = loadSelectableOttApps()
        if (apps.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_no_extra_apps), Toast.LENGTH_SHORT).show()
            return
        }

        val current = prefs.customOttPackages
        val labels = apps.map { it.label }.toTypedArray()
        val checked = BooleanArray(apps.size) { idx -> apps[idx].packageName in current }

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.dialog_ott_title))
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(getString(R.string.action_save)) { _, _ ->
                val selected = LinkedHashSet<String>()
                for (i in apps.indices) {
                    if (checked[i]) {
                        selected.add(apps[i].packageName)
                    }
                }
                prefs.customOttPackages = selected
                updateCustomOttSummary()
                val msg = if (selected.isEmpty()) {
                    getString(R.string.toast_ott_cleared)
                } else {
                    getString(R.string.toast_ott_saved, selected.size)
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(getString(R.string.action_clear_all)) { _, _ ->
                prefs.customOttPackages = emptySet()
                updateCustomOttSummary()
                Toast.makeText(this, getString(R.string.toast_ott_cleared), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun checkForUpdates() {
        binding.btnCheckUpdate.isEnabled = false
        binding.btnCheckUpdate.text = getString(R.string.btn_checking_update)

        Thread {
            val release = try {
                UpdateChecker.checkLatestRelease()
            } catch (_: Throwable) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                binding.btnCheckUpdate.isEnabled = true
                binding.btnCheckUpdate.text = getString(R.string.btn_check_update)

                if (release == null) {
                    Toast.makeText(
                        this,
                        getString(R.string.toast_update_check_failed),
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }

                if (!UpdateChecker.isNewerVersion(release.versionName, BuildConfig.VERSION_NAME)) {
                    Toast.makeText(
                        this,
                        getString(R.string.toast_update_up_to_date, BuildConfig.VERSION_NAME),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }

                showUpdateAvailableDialog(release)
            }
        }.start()
    }

    private fun showUpdateAvailableDialog(release: ReleaseInfo) {
        val message = buildString {
            append(
                getString(
                    R.string.dialog_update_message_default,
                    BuildConfig.VERSION_NAME,
                    release.versionName
                )
            )
            if (release.sizeBytes > 0L) {
                val mb = release.sizeBytes / (1024.0 * 1024.0)
                append(String.format(" (%.1f MB)", mb))
            }
            if (release.notes.isNotBlank()) {
                append("\n\n").append(release.notes.take(400))
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.dialog_update_title, release.versionName))
            .setMessage(message)
            .setPositiveButton(getString(R.string.action_update_now)) { _, _ ->
                if (!UpdateChecker.canRequestInstallPackages(this)) {
                    Toast.makeText(
                        this,
                        getString(R.string.toast_update_install_permission),
                        Toast.LENGTH_LONG
                    ).show()
                    UpdateChecker.openInstallPermissionSettings(this)
                } else {
                    downloadAndInstallApk(release)
                }
            }
            .setNegativeButton(getString(R.string.action_later), null)
            .show()
    }

    private fun downloadAndInstallApk(release: ReleaseInfo) {
        val progressDialog = MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.dialog_downloading_title, release.versionName))
            .setMessage("0%")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            try {
                val apkFile = UpdateChecker.downloadApk(this, release) { pct, _, _ ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && progressDialog.isShowing) {
                            progressDialog.setMessage("$pct%")
                        }
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    UpdateChecker.launchApkInstaller(this, apkFile)
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    Toast.makeText(
                        this,
                        getString(R.string.toast_update_download_failed, e.message ?: "unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }
}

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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.watchbridge.app.BuildConfig
import com.watchbridge.app.R
import com.watchbridge.app.data.Prefs
import com.watchbridge.app.data.SupportedApps
import com.watchbridge.app.databinding.ActivityMainBinding
import com.watchbridge.app.notify.WatchNotifier
import com.watchbridge.app.service.WatchBridgeListenerService

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val prefsChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_LAST_MAPS_DEBUG) {
            runOnUiThread { updateLastDebugView() }
        }
    }

    private val postNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshStatuses()
            val msg = if (granted) {
                "Đã cấp quyền hiện thông báo"
            } else {
                "Chưa cấp quyền hiện thông báo — chưa thể gửi sang đồng hồ"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = Prefs(this)
        WatchNotifier.ensureChannels(this)

        setupUi()
        refreshStatuses()
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnChangeListener(prefsChangeListener)
    }

    override fun onStop() {
        prefs.unregisterOnChangeListener(prefsChangeListener)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (WatchBridgeListenerService.isListenerEnabled(this) && !WatchBridgeListenerService.isConnected) {
            WatchBridgeListenerService.requestRebindSafe(this)
        }
        refreshStatuses()
    }

    private fun setupUi() {
        binding.tvVersion.text = "Phiên bản ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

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
            val blocker = WatchNotifier.diagnosePosting(this, WatchNotifier.CHANNEL_NAV)
            if (blocker != null) {
                Toast.makeText(this, blocker, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val useText = prefs.useTextDirections
            val sent = WatchNotifier.sendTestNav(this, useText = useText)
            val msg = when {
                !sent -> "Không gửi được thông báo"
                useText -> "Đã gửi test chế độ chữ (RT3)"
                else -> "Đã gửi test chế độ mũi tên (Band 7)"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnTestCall.setOnClickListener {
            if (!ensurePostPermissionOrPrompt()) return@setOnClickListener
            val sent = WatchNotifier.sendTestCall(this)
            val msg = if (sent) "Đã gửi cuộc gọi mẫu Zalo" else "Không gửi được thông báo"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnScanMaps.setOnClickListener {
            if (!WatchBridgeListenerService.isListenerEnabled(this)) {
                Toast.makeText(this, "Hãy bật quyền đọc thông báo trước", Toast.LENGTH_SHORT).show()
                openNotificationListenerSettings()
                return@setOnClickListener
            }
            if (!WatchBridgeListenerService.isConnected) {
                WatchBridgeListenerService.requestRebindSafe(this)
                Toast.makeText(this, "Service đang kết nối lại, thử lại sau 2 giây", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val found = WatchBridgeListenerService.triggerActiveMapsScan(forceEmit = true)
            updateLastDebugView()
            val msg = if (found) "Đã quét & xử lý thông báo Maps" else "Chưa thấy thông báo chỉ đường Maps"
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
                binding.tvListenerStatus.text = "Đọc thông báo: Đã bật (đang nối…)"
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
        val blocker = WatchNotifier.diagnosePosting(this, WatchNotifier.CHANNEL_NAV)
        binding.tvLastMapsDebug.text = buildString {
            if (blocker != null) {
                append("⚠ ").append(blocker).append("\n")
            }
            if (lastDebug.isNotBlank()) {
                append(lastDebug)
            } else {
                append("Chưa bắt được thông báo Maps nào")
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
            binding.tvCustomOttSummary.text = "Tự thêm: chưa chọn app nào"
        } else {
            val names = custom.map { resolveInstalledAppLabel(it) }.sortedBy { it.lowercase() }
            binding.tvCustomOttSummary.text = "Đã tự thêm (${names.size}): ${names.joinToString(", ")}"
        }
    }

    private fun showCustomOttAppPicker() {
        val apps = loadSelectableOttApps()
        if (apps.isEmpty()) {
            Toast.makeText(this, "Không tìm thấy app nào khác để thêm", Toast.LENGTH_SHORT).show()
            return
        }

        val current = prefs.customOttPackages
        val labels = apps.map { "${it.label}\n${it.packageName}" }.toTypedArray()
        val checked = BooleanArray(apps.size) { idx -> apps[idx].packageName in current }

        MaterialAlertDialogBuilder(this)
            .setTitle("Chọn thêm app gọi OTT")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Lưu") { _, _ ->
                val selected = LinkedHashSet<String>()
                for (i in apps.indices) {
                    if (checked[i]) {
                        selected.add(apps[i].packageName)
                    }
                }
                prefs.customOttPackages = selected
                updateCustomOttSummary()
                val msg = if (selected.isEmpty()) {
                    "Đã xóa danh sách app tự thêm"
                } else {
                    "Đã lưu ${selected.size} app OTT tự thêm"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Bỏ chọn hết") { _, _ ->
                prefs.customOttPackages = emptySet()
                updateCustomOttSummary()
                Toast.makeText(this, "Đã bỏ chọn hết app tự thêm", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
}

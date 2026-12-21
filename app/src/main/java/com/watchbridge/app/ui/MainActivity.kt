package com.watchbridge.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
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
import com.watchbridge.app.BuildConfig
import com.watchbridge.app.R
import com.watchbridge.app.data.Prefs
import com.watchbridge.app.databinding.ActivityMainBinding
import com.watchbridge.app.notify.WatchNotifier
import com.watchbridge.app.service.WatchBridgeListenerService

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs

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

    override fun onResume() {
        super.onResume()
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
    }

    private fun updateThresholdLabel(meters: Int) {
        binding.tvThresholdLabel.text = getString(R.string.label_threshold, meters)
    }

    private fun refreshStatuses() {
        val listenerEnabled = WatchBridgeListenerService.isListenerEnabled(this)
        if (listenerEnabled) {
            binding.tvListenerStatus.text = getString(R.string.status_listener_on)
            binding.tvListenerStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            binding.tvListenerStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
        } else {
            binding.tvListenerStatus.text = getString(R.string.status_listener_off)
            binding.tvListenerStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
            binding.tvListenerStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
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

        val lastDebug = prefs.lastMapsDebug
        binding.tvLastMapsDebug.text = if (lastDebug.isNotBlank()) {
            lastDebug
        } else {
            "Chưa bắt được thông báo Maps nào"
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
}

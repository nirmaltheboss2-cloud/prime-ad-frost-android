package com.primeadfrost.app

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var previewOverlay: FrostOverlayManager
    private lateinit var previewAudio: AudioMuteController
    private var previewActive = false

    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvA11yStatus: TextView
    private lateinit var btnGrantOverlay: Button
    private lateinit var btnGrantA11y: Button
    private lateinit var tvLastHint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        previewAudio = AudioMuteController(this)
        previewOverlay = FrostOverlayManager(this) {
            stopPreview()
        }

        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvA11yStatus = findViewById(R.id.tvA11yStatus)
        btnGrantOverlay = findViewById(R.id.btnGrantOverlay)
        btnGrantA11y = findViewById(R.id.btnGrantA11y)
        tvLastHint = findViewById(R.id.tvLastHint)

        val swEnabled = findViewById<MaterialSwitch>(R.id.swEnabled)
        val swFrost = findViewById<MaterialSwitch>(R.id.swFrost)
        val swMute = findViewById<MaterialSwitch>(R.id.swMute)
        val sbOpacity = findViewById<SeekBar>(R.id.sbOpacity)
        val tvOpacityVal = findViewById<TextView>(R.id.tvOpacityVal)
        val sbBlur = findViewById<SeekBar>(R.id.sbBlur)
        val tvBlurVal = findViewById<TextView>(R.id.tvBlurVal)
        val btnPreview = findViewById<Button>(R.id.btnPreview)
        val etCustomKeyword = findViewById<EditText>(R.id.etCustomKeyword)

        // Initialize UI from preferences
        swEnabled.isChecked = prefs.enabled
        swFrost.isChecked = prefs.frostEnabled
        swMute.isChecked = prefs.muteEnabled

        // Opacity SeekBar: 0..25 maps to 75%..100%
        sbOpacity.max = 25
        sbOpacity.progress = prefs.frostOpacity - 75
        tvOpacityVal.text = "${prefs.frostOpacity}%"

        // Blur SeekBar: 0..100 maps to 20..120
        sbBlur.max = 100
        sbBlur.progress = prefs.blurRadius - 20
        tvBlurVal.text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${prefs.blurRadius}px"
        } else {
            "${prefs.blurRadius}px (Android 12+ blur)"
        }

        etCustomKeyword.setText(prefs.customKeyword)

        swEnabled.setOnCheckedChangeListener { _, checked -> prefs.enabled = checked }
        swFrost.setOnCheckedChangeListener { _, checked -> prefs.frostEnabled = checked }
        swMute.setOnCheckedChangeListener { _, checked -> prefs.muteEnabled = checked }

        sbOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 75 + progress
                prefs.frostOpacity = pct
                tvOpacityVal.text = "$pct%"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        sbBlur.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val radius = 20 + progress
                prefs.blurRadius = radius
                tvBlurVal.text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    "${radius}px"
                } else {
                    "${radius}px (Android 12+ blur)"
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        etCustomKeyword.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                prefs.customKeyword = s?.toString() ?: ""
            }
        })

        btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        btnGrantA11y.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnPreview.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(
                    this,
                    "Grant 'Display over other apps' permission first.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            if (previewActive) {
                stopPreview()
            } else {
                previewActive = true
                if (prefs.muteEnabled) previewAudio.setMuted(true)
                previewOverlay.showFrost(
                    label = "Preview Mode — Tap View Ad to close",
                    opacityPct = prefs.frostOpacity,
                    blurRadius = prefs.blurRadius
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    override fun onDestroy() {
        stopPreview()
        super.onDestroy()
    }

    private fun stopPreview() {
        previewActive = false
        previewAudio.release()
        previewOverlay.hideAll()
    }

    private fun refreshPermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        tvOverlayStatus.text = if (overlayOk) "Granted" else "Required"
        tvOverlayStatus.setTextColor(if (overlayOk) 0xFF38BDF8.toInt() else 0xFFF59E0B.toInt())
        btnGrantOverlay.text = if (overlayOk) "Manage" else "Grant"

        val a11yOk = isAccessibilityServiceEnabled()
        tvA11yStatus.text = if (a11yOk) "Running" else "Off"
        tvA11yStatus.setTextColor(if (a11yOk) 0xFF38BDF8.toInt() else 0xFFF59E0B.toInt())
        btnGrantA11y.text = if (a11yOk) "Manage" else "Enable"

        val hint = prefs.lastDetectedHint
        tvLastHint.text = if (hint.isNotBlank()) {
            "Last detected ad label: $hint"
        } else {
            "Waiting for Prime Video ad break..."
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, PrimeAdAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}

package com.primeadfrost.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class PrimeAdAccessibilityService : AccessibilityService() {

    private lateinit var prefs: Prefs
    private lateinit var audioController: AudioMuteController
    private lateinit var overlayManager: FrostOverlayManager

    private val handler = Handler(Looper.getMainLooper())
    private var scanScheduled = false
    private var adEndPending = false

    private var isAdRunning = false
    private var userViewingAd = false
    private var lastAdLabel = ""

    private val primePackages = setOf(
        "com.amazon.avod.thirdpartyclient",
        "com.amazon.amazonvideo.livingroom"
    )

    // Known view-id tokens for Prime Video ad UI elements
    private val adViewIdTokens = listOf(
        "ad_timer",
        "ad_badge",
        "ad_countdown",
        "ad_indicator",
        "ad_label",
        "ad_break",
        "adtimeindicator",
        "commercial_indicator"
    )

    // Strict ad text patterns (avoids matching movie titles or catalog cards)
    private val adTextPatterns = listOf(
        Regex("^ad\\s*\\d+\\s*of\\s*\\d+.*", RegexOption.IGNORE_CASE),
        Regex("^ad\\s*[•·:\\-|]\\s*\\d+:\\d+.*", RegexOption.IGNORE_CASE),
        Regex("^ad\\s+\\d+:\\d+$", RegexOption.IGNORE_CASE),
        Regex("^advertisement$", RegexOption.IGNORE_CASE),
        Regex("^your video will resume.*", RegexOption.IGNORE_CASE),
        Regex("^ad ends in\\s*\\d+.*", RegexOption.IGNORE_CASE),
        Regex("^\\d+\\s*of\\s*\\d+\\s*[•·\\-|]\\s*\\d+:\\d+$", RegexOption.IGNORE_CASE)
    )

    private val scanRunnable = Runnable {
        scanScheduled = false
        performScan()
    }

    private val releaseAdRunnable = Runnable {
        adEndPending = false
        val detection = inspectCurrentWindow()
        if (!detection.detected) {
            isAdRunning = false
            userViewingAd = false
            lastAdLabel = ""
            applyCurrentState()
        }
    }

    // Periodic heartbeat while an ad is active to catch when the ad ends cleanly
    private val activeAdPollRunnable = object : Runnable {
        override fun run() {
            if (!isAdRunning) return
            performScan()
            if (isAdRunning) {
                handler.postDelayed(this, 600L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs(this)
        audioController = AudioMuteController(this)
        overlayManager = FrostOverlayManager(this) {
            if (isAdRunning) {
                userViewingAd = !userViewingAd
                applyCurrentState()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // If user switched out of Prime Video (ignoring our own overlay package), reset immediately
        if (pkg != packageName && pkg !in primePackages) {
            if (isAdRunning) {
                clearAdStateImmediately()
            }
            return
        }

        if (!prefs.enabled) {
            if (isAdRunning) {
                clearAdStateImmediately()
            }
            return
        }

        if (!scanScheduled) {
            scanScheduled = true
            handler.postDelayed(scanRunnable, SCAN_THROTTLE_MS)
        }
    }

    override fun onInterrupt() {
        clearAdStateImmediately()
    }

    override fun onDestroy() {
        clearAdStateImmediately()
        super.onDestroy()
    }

    private fun performScan() {
        if (!prefs.enabled) {
            clearAdStateImmediately()
            return
        }

        val detection = inspectCurrentWindow()

        if (detection.detected) {
            if (adEndPending) {
                handler.removeCallbacks(releaseAdRunnable)
                adEndPending = false
            }
            lastAdLabel = detection.label
            if (detection.label.isNotBlank()) {
                prefs.lastDetectedHint = detection.label
            }
            if (!isAdRunning) {
                isAdRunning = true
                userViewingAd = false
                handler.removeCallbacks(activeAdPollRunnable)
                handler.postDelayed(activeAdPollRunnable, 600L)
            }
            applyCurrentState()
        } else if (isAdRunning && !adEndPending) {
            // Grace period so back-to-back ads (Ad 1 of 2 -> Ad 2 of 2) don't flash
            adEndPending = true
            handler.postDelayed(releaseAdRunnable, AD_END_GRACE_MS)
        }
    }

    private fun applyCurrentState() {
        if (!isAdRunning || !prefs.enabled) {
            audioController.setMuted(false)
            overlayManager.hideAll()
            return
        }

        if (userViewingAd) {
            audioController.setMuted(false)
            overlayManager.showPeekPill()
        } else {
            audioController.setMuted(prefs.muteEnabled)
            if (prefs.frostEnabled) {
                overlayManager.showFrost(
                    label = lastAdLabel,
                    opacityPct = prefs.frostOpacity,
                    blurRadius = prefs.blurRadius
                )
            } else {
                overlayManager.hideAll()
            }
        }
    }

    private fun clearAdStateImmediately() {
        handler.removeCallbacks(scanRunnable)
        handler.removeCallbacks(releaseAdRunnable)
        handler.removeCallbacks(activeAdPollRunnable)
        scanScheduled = false
        adEndPending = false
        isAdRunning = false
        userViewingAd = false
        lastAdLabel = ""
        if (::audioController.isInitialized) audioController.release()
        if (::overlayManager.isInitialized) overlayManager.hideAll()
    }

    private data class DetectionResult(val detected: Boolean, val label: String = "")

    private fun inspectCurrentWindow(): DetectionResult {
        val root = rootInActiveWindow ?: return DetectionResult(false)
        val pkg = root.packageName?.toString()
        if (pkg !in primePackages) {
            return DetectionResult(false)
        }
        val customKw = prefs.customKeyword.lowercase()
        return searchNode(root, customKw, depth = 0)
    }

    private fun searchNode(
        node: AccessibilityNodeInfo?,
        customKeyword: String,
        depth: Int
    ): DetectionResult {
        if (node == null || depth > MAX_TREE_DEPTH) return DetectionResult(false)

        if (node.isVisibleToUser) {
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            val text = node.text?.toString()?.trim()?.replace(Regex("\\s+"), " ") ?: ""
            val desc = node.contentDescription?.toString()?.trim()?.replace(Regex("\\s+"), " ") ?: ""

            // 1. Optional user-defined keyword / view-ID substring
            if (customKeyword.isNotEmpty()) {
                if (viewId.contains(customKeyword) ||
                    text.lowercase().contains(customKeyword) ||
                    desc.lowercase().contains(customKeyword)
                ) {
                    val label = text.ifEmpty { desc.ifEmpty { "Ad playing" } }
                    return DetectionResult(true, label)
                }
            }

            // 2. Known Prime Video ad view IDs
            if (viewId.isNotEmpty()) {
                for (token in adViewIdTokens) {
                    if (viewId.contains(token)) {
                        val label = text.ifEmpty { desc.ifEmpty { "Ad playing" } }
                        return DetectionResult(true, label)
                    }
                }
            }

            // 3. Strict text / contentDescription match on short labels
            for (candidate in listOf(text, desc)) {
                if (candidate.isNotEmpty() && candidate.length <= 60) {
                    for (pattern in adTextPatterns) {
                        if (pattern.matches(candidate)) {
                            return DetectionResult(true, candidate)
                        }
                    }
                }
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            val result = searchNode(child, customKeyword, depth + 1)
            if (result.detected) {
                return result
            }
        }
        return DetectionResult(false)
    }

    companion object {
        private const val SCAN_THROTTLE_MS = 250L
        private const val AD_END_GRACE_MS = 1200L
        private const val MAX_TREE_DEPTH = 24
    }
}

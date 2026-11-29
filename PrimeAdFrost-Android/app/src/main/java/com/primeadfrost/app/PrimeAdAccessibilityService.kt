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
    private var lastTimerText = ""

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

    // Matches countdown values like "0:24", "00:24", "1:05", or "24s"
    private val countdownRegex = Regex("\\b(\\d{1,2}:\\d{2}|\\d{1,3}s)\\b", RegexOption.IGNORE_CASE)
    private val pureCountdownRegex = Regex("^\\d{1,2}:\\d{2}$|^\\d{1,3}s$", RegexOption.IGNORE_CASE)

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
            lastTimerText = ""
            applyCurrentState()
        }
    }

    // Periodic heartbeat while an ad is active so the timer ticks smoothly every second
    private val activeAdPollRunnable = object : Runnable {
        override fun run() {
            if (!isAdRunning) return
            performScan()
            if (isAdRunning) {
                handler.postDelayed(this, ACTIVE_POLL_MS)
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
            if (detection.timerText.isNotBlank()) {
                lastTimerText = detection.timerText
                prefs.lastDetectedHint = detection.timerText
            } else if (lastTimerText.isBlank()) {
                lastTimerText = "--:--"
            }
            if (!isAdRunning) {
                isAdRunning = true
                userViewingAd = false
                handler.removeCallbacks(activeAdPollRunnable)
                handler.postDelayed(activeAdPollRunnable, ACTIVE_POLL_MS)
            }
            applyCurrentState()
        } else if (isAdRunning && !adEndPending) {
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
                    timerText = lastTimerText,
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
        lastTimerText = ""
        if (::audioController.isInitialized) audioController.release()
        if (::overlayManager.isInitialized) overlayManager.hideAll()
    }

    private data class DetectionResult(val detected: Boolean, val timerText: String = "")

    private class ScanCollector {
        var adDetected = false
        var bestTimerText = ""
        var bestBadgeText = ""
        val standaloneCountdowns = mutableListOf<String>()
    }

    private fun inspectCurrentWindow(): DetectionResult {
        val root = rootInActiveWindow ?: return DetectionResult(false)
        val pkg = root.packageName?.toString()
        if (pkg !in primePackages) {
            return DetectionResult(false)
        }
        val customKw = prefs.customKeyword.lowercase()
        val collector = ScanCollector()
        collectAdSignals(root, customKw, depth = 0, collector = collector)

        if (!collector.adDetected) {
            return DetectionResult(false)
        }

        val resolvedTimer = when {
            collector.bestTimerText.isNotEmpty() -> collector.bestTimerText
            collector.standaloneCountdowns.isNotEmpty() -> {
                val countdown = collector.standaloneCountdowns.first()
                if (collector.bestBadgeText.isNotEmpty() &&
                    !collector.bestBadgeText.contains(countdown)
                ) {
                    "${collector.bestBadgeText} • $countdown"
                } else {
                    countdown
                }
            }
            collector.bestBadgeText.isNotEmpty() -> collector.bestBadgeText
            else -> "--:--"
        }

        return DetectionResult(true, resolvedTimer)
    }

    private fun collectAdSignals(
        node: AccessibilityNodeInfo?,
        customKeyword: String,
        depth: Int,
        collector: ScanCollector
    ) {
        if (node == null || depth > MAX_TREE_DEPTH) return

        if (node.isVisibleToUser) {
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            val text = node.text?.toString()?.trim()?.replace(Regex("\\s+"), " ") ?: ""
            val desc = node.contentDescription?.toString()?.trim()?.replace(Regex("\\s+"), " ") ?: ""

            var nodeIsAdSignal = false

            if (customKeyword.isNotEmpty()) {
                if (viewId.contains(customKeyword) ||
                    text.lowercase().contains(customKeyword) ||
                    desc.lowercase().contains(customKeyword)
                ) {
                    nodeIsAdSignal = true
                }
            }

            if (!nodeIsAdSignal && viewId.isNotEmpty()) {
                for (token in adViewIdTokens) {
                    if (viewId.contains(token)) {
                        nodeIsAdSignal = true
                        break
                    }
                }
            }

            if (!nodeIsAdSignal) {
                for (candidate in listOf(text, desc)) {
                    if (candidate.isNotEmpty() && candidate.length <= 60) {
                        for (pattern in adTextPatterns) {
                            if (pattern.matches(candidate)) {
                                nodeIsAdSignal = true
                                break
                            }
                        }
                    }
                    if (nodeIsAdSignal) break
                }
            }

            if (nodeIsAdSignal) {
                collector.adDetected = true
                val label = text.ifEmpty { desc }
                if (label.isNotEmpty()) {
                    if (countdownRegex.containsMatchIn(label)) {
                        if (collector.bestTimerText.isEmpty()) {
                            collector.bestTimerText = label
                        }
                    } else if (collector.bestBadgeText.isEmpty()) {
                        collector.bestBadgeText = label
                    }
                }
            } else {
                for (candidate in listOf(text, desc)) {
                    if (candidate.isNotEmpty() && candidate.length <= 10 && pureCountdownRegex.matches(candidate)) {
                        collector.standaloneCountdowns.add(candidate)
                    }
                }
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectAdSignals(child, customKeyword, depth + 1, collector)
        }
    }

    companion object {
        private const val SCAN_THROTTLE_MS = 200L
        private const val ACTIVE_POLL_MS = 300L
        private const val AD_END_GRACE_MS = 1200L
        private const val MAX_TREE_DEPTH = 24
    }
}

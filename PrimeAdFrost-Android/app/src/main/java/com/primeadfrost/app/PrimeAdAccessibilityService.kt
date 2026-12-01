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
    private var muteChecksRemaining = 0

    private val primePackages = setOf(
        "com.amazon.avod.thirdpartyclient",
        "com.amazon.amazonvideo.livingroom"
    )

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

    private val adTextPatterns = listOf(
        Regex("^ad\\s*\\d+\\s*of\\s*\\d+.*", RegexOption.IGNORE_CASE),
        Regex("^ad\\s*[-•·:|]\\s*\\d{1,2}:\\d{2}.*", RegexOption.IGNORE_CASE),
        Regex("^ad\\s+\\d{1,2}:\\d{2}.*", RegexOption.IGNORE_CASE),
        Regex("^ad\\s*[-•·:|]\\s*learn\\s*more.*", RegexOption.IGNORE_CASE),
        Regex("^advertisement$", RegexOption.IGNORE_CASE),
        Regex("^your video will resume.*", RegexOption.IGNORE_CASE),
        Regex("^ad ends in\\s*\\d+.*", RegexOption.IGNORE_CASE),
        Regex("^\\d+\\s*of\\s*\\d+\\s*[-•·|]\\s*\\d{1,2}:\\d{2}.*", RegexOption.IGNORE_CASE)
    )

    private val countdownRegex = Regex("\\b(\\d{1,2}:\\d{2}|\\d{1,3}s)\\b", RegexOption.IGNORE_CASE)
    private val pureCountdownRegex = Regex("^\\d{1,2}:\\d{2}$|^\\d{1,3}s$", RegexOption.IGNORE_CASE)
    private val exactAdWordRegex = Regex("^ad$", RegexOption.IGNORE_CASE)
    private val learnMoreRegex = Regex("^learn\\s*more$", RegexOption.IGNORE_CASE)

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
            stopMuteCheckLoop()
            applyCurrentState()
        }
    }

    // Check every 1 second for 5 seconds when the overlay is triggered
    private val muteCheckRunnable = object : Runnable {
        override fun run() {
            if (!isAdRunning || userViewingAd || !prefs.enabled || !prefs.muteEnabled) {
                muteChecksRemaining = 0
                return
            }
            audioController.ensureMuted()
            muteChecksRemaining -= 1
            if (muteChecksRemaining > 0) {
                handler.postDelayed(this, MUTE_CHECK_INTERVAL_MS)
            }
        }
    }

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
            val newlyStarted = !isAdRunning
            if (newlyStarted) {
                isAdRunning = true
                userViewingAd = false
                handler.removeCallbacks(activeAdPollRunnable)
                handler.postDelayed(activeAdPollRunnable, ACTIVE_POLL_MS)
                startMuteCheckLoop()
            }
            applyCurrentState()
        } else if (isAdRunning && !adEndPending) {
            adEndPending = true
            handler.postDelayed(releaseAdRunnable, AD_END_GRACE_MS)
        }
    }

    private fun startMuteCheckLoop() {
        stopMuteCheckLoop()
        muteChecksRemaining = MUTE_CHECK_COUNT
        handler.postDelayed(muteCheckRunnable, MUTE_CHECK_INTERVAL_MS)
    }

    private fun stopMuteCheckLoop() {
        muteChecksRemaining = 0
        handler.removeCallbacks(muteCheckRunnable)
    }

    private fun applyCurrentState() {
        if (!isAdRunning || !prefs.enabled) {
            stopMuteCheckLoop()
            overlayManager.hideAll()
            audioController.setMuted(false)
            return
        }

        if (userViewingAd) {
            stopMuteCheckLoop()
            overlayManager.showPeekPill()
            audioController.setMuted(false)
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
        stopMuteCheckLoop()
        scanScheduled = false
        adEndPending = false
        isAdRunning = false
        userViewingAd = false
        lastTimerText = ""
        if (::overlayManager.isInitialized) overlayManager.hideAll()
        if (::audioController.isInitialized) audioController.release()
    }

    private data class DetectionResult(val detected: Boolean, val timerText: String = "")

    private class ScanCollector {
        var isBrowseScreen = false
        var adDetected = false
        var sawExactAdWord = false
        var sawLearnMore = false
        var bestTimerText = ""
        var bestBadgeText = ""
        val standaloneCountdowns = mutableListOf<String>()
    }

    private fun normalizeText(raw: CharSequence?): String {
        if (raw == null) return ""
        return raw.toString()
            .replace('\u2013', '-')
            .replace('\u2014', '-')
            .replace('\u2212', '-')
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun inspectCurrentWindow(): DetectionResult {
        val root = rootInActiveWindow ?: return DetectionResult(false)
        val pkg = root.packageName?.toString()
        if (pkg !in primePackages) {
            return DetectionResult(false)
        }

        val customKw = normalizeText(prefs.customKeyword)
        val customRegex = if (customKw.isNotEmpty()) {
            Regex("\\b${Regex.escape(customKw)}\\b", RegexOption.IGNORE_CASE)
        } else {
            null
        }

        val collector = ScanCollector()
        collectAdSignals(root, customKw.lowercase(), customRegex, depth = 0, collector = collector)

        if (collector.isBrowseScreen) {
            return DetectionResult(false)
        }

        if (!collector.adDetected && collector.sawExactAdWord &&
            (collector.sawLearnMore || collector.standaloneCountdowns.isNotEmpty())
        ) {
            collector.adDetected = true
        }

        if (!collector.adDetected) {
            return DetectionResult(false)
        }

        val resolvedTimer = when {
            collector.bestTimerText.isNotEmpty() -> {
                countdownRegex.find(collector.bestTimerText)?.value ?: collector.bestTimerText
            }
            collector.standaloneCountdowns.isNotEmpty() -> collector.standaloneCountdowns.first()
            collector.bestBadgeText.isNotEmpty() -> collector.bestBadgeText
            else -> "--:--"
        }

        return DetectionResult(true, resolvedTimer)
    }

    private fun collectAdSignals(
        node: AccessibilityNodeInfo?,
        customKeywordLower: String,
        customRegex: Regex?,
        depth: Int,
        collector: ScanCollector
    ) {
        if (node == null || depth > MAX_TREE_DEPTH) return

        if (node.isVisibleToUser) {
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            val text = normalizeText(node.text)
            val desc = normalizeText(node.contentDescription)

            if (viewId.contains("bottom_nav") || viewId.contains("navigation_bar") ||
                viewId.contains("tab_bar")
            ) {
                collector.isBrowseScreen = true
                return
            }

            if (exactAdWordRegex.matches(text) || exactAdWordRegex.matches(desc)) {
                collector.sawExactAdWord = true
            }
            if (learnMoreRegex.matches(text) || learnMoreRegex.matches(desc)) {
                collector.sawLearnMore = true
            }

            var nodeIsAdSignal = false

            if (customKeywordLower.isNotEmpty() && customRegex != null) {
                if (viewId.contains(customKeywordLower) ||
                    customRegex.containsMatchIn(text) ||
                    customRegex.containsMatchIn(desc)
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
                    if (candidate.isNotEmpty() && candidate.length <= 10 &&
                        pureCountdownRegex.matches(candidate)
                    ) {
                        collector.standaloneCountdowns.add(candidate)
                    }
                }
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectAdSignals(child, customKeywordLower, customRegex, depth + 1, collector)
        }
    }

    companion object {
        private const val SCAN_THROTTLE_MS = 200L
        private const val ACTIVE_POLL_MS = 300L
        private const val AD_END_GRACE_MS = 1200L
        private const val MUTE_CHECK_INTERVAL_MS = 1000L
        private const val MUTE_CHECK_COUNT = 5
        private const val MAX_TREE_DEPTH = 24
    }
}

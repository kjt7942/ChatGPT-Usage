package com.guberdev.codexusage

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.res.ColorStateList
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private lateinit var updateButton: Button
    private var checkingUpdate = false
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var percentText: TextView
    private lateinit var resetText: TextView
    private lateinit var updatedText: TextView
    private lateinit var statusText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var primaryTitleText: TextView
    private lateinit var weeklyBalanceCard: LinearLayout
    private lateinit var weeklyPercentText: TextView
    private lateinit var weeklyProgress: ProgressBar
    private lateinit var weeklyResetText: TextView
    private lateinit var additionalContainer: LinearLayout
    private lateinit var loginButton: Button
    private lateinit var refreshButton: Button
    private lateinit var logoutButton: Button
    private lateinit var codePanel: LinearLayout
    private lateinit var codeText: TextView
    private var promotionButton: Button? = null
    private var pendingDeviceCode: DeviceCode? = null
    @Volatile private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildContent())
        requestNotificationPermission()
        checkForUpdate(interactive = false)
        render(UsageStore(this).load())
    }

    override fun onStart() {
        super.onStart()
        if (SecureTokenStore(this).load() == null) return
        RefreshCoordinator.refresh(this) { result ->
            if (!destroyed && result is RefreshResult.Success) render(result.snapshot)
        }
    }

    override fun onResume() {
        super.onResume()
        if (SecureTokenStore(this).load() != null) {
            UsageBackupJobService.schedule(this)
            NotificationHelper.showMonitor(this)
        }
        updatePromotionButton()
        render(UsageStore(this).load())
    }

    override fun onDestroy() {
        destroyed = true
        executor.shutdownNow()
        updateExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildContent(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(30), dp(20), dp(40))
            setBackgroundColor(color(R.color.screen_background))
        }

        root.addView(
            ImageView(this).apply {
                setImageResource(R.mipmap.ic_launcher)
                contentDescription = "OpenAI Codex usage gauge"
                adjustViewBounds = true
            },
            LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        root.addView(title(getString(R.string.app_name)))
        root.addView(
            bodyText("Unofficial companion for OpenAI Codex", color(R.color.text_secondary)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
        root.addView(spacer(18))

        val usageCard = card()
        primaryTitleText = sectionTitle("Current balance").apply {
            textSize = 16f
            setTextColor(color(R.color.theme_accent))
            setPadding(0, 0, 0, dp(2))
        }
        usageCard.addView(primaryTitleText)
        percentText = TextView(this).apply {
            text = "—"
            textSize = 48f
            setTextColor(color(R.color.text_primary))
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        usageCard.addView(percentText)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(color(R.color.theme_accent))
            progressBackgroundTintList = ColorStateList.valueOf(color(R.color.screen_background))
        }
        usageCard.addView(
            progress,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16)).apply {
                topMargin = dp(14)
                bottomMargin = dp(14)
            },
        )
        resetText = bodyText("Resets —", color(R.color.text_primary))
        updatedText = bodyText("Not updated yet", color(R.color.text_secondary))
        statusText = bodyText("Sign in with ChatGPT", color(R.color.theme_accent))
        usageCard.addView(resetText)
        usageCard.addView(updatedText)
        usageCard.addView(statusText)
        additionalContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        usageCard.addView(additionalContainer)
        root.addView(usageCard)

        weeklyBalanceCard = card().apply {
            val header = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
            }
            header.addView(
                sectionTitle("Weekly balance").apply {
                    textSize = 18f
                    setTextColor(color(R.color.text_primary))
                    setPadding(0, 0, 0, 0)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            weeklyPercentText = TextView(this@MainActivity).apply {
                text = "—"
                textSize = 20f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.theme_accent))
            }
            header.addView(weeklyPercentText)
            addView(header)
            weeklyProgress = ProgressBar(
                this@MainActivity,
                null,
                android.R.attr.progressBarStyleHorizontal,
            ).apply {
                max = 100
                progressTintList = ColorStateList.valueOf(color(R.color.theme_accent))
                progressBackgroundTintList = ColorStateList.valueOf(color(R.color.screen_background))
            }
            addView(
                weeklyProgress,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(12)).apply {
                    topMargin = dp(12)
                },
            )
            weeklyResetText = bodyText("Resets —", color(R.color.text_secondary))
            addView(weeklyResetText)
            visibility = View.GONE
        }
        root.addView(
            weeklyBalanceCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) },
        )
        root.addView(spacer(14))

        root.addView(spacer(14))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val settingsCard = card()
            settingsCard.addView(sectionTitle("Notification settings"))
            promotionButton = Button(this).apply {
                setOnClickListener { openPromotionSettings() }
            }
            settingsCard.addView(promotionButton)
            settingsCard.addView(
                bodyText(
                    "Allow promoted notifications to keep the current percentage in the status bar.",
                    color(R.color.text_secondary),
                ),
            )
            root.addView(settingsCard)
            root.addView(spacer(14))
        }

        codePanel = card().apply { visibility = View.GONE }
        codePanel.addView(sectionTitle("Sign in with ChatGPT"))
        codePanel.addView(bodyText("브라우저에 아래 인증 코드를 직접 입력하세요.", color(R.color.text_secondary)))
        codeText = TextView(this).apply {
            textSize = 30f
            setTextIsSelectable(true)
            setTextColor(color(R.color.text_primary))
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(12), 0, dp(12))
        }
        codePanel.addView(codeText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        codePanel.addView(actionButton("인증 코드 복사") { copyDeviceCode() })
        codePanel.addView(
            Button(this).apply {
                text = "ChatGPT 인증 페이지 열기"
                setOnClickListener {
                    pendingDeviceCode?.let { openDeviceLogin(it) }
                }
            },
        )
        root.addView(codePanel)
        root.addView(spacer(14))

        loginButton = actionButton("Sign in with ChatGPT") { startDeviceLogin() }
        refreshButton = actionButton("Refresh now") { refreshNow() }
        root.addView(loginButton)
        root.addView(refreshButton)
        root.addView(actionButton("Add Quick Settings tile") { requestTile() })
        root.addView(actionButton("Add Home screen widget") { requestWidget() })
        logoutButton = actionButton("Sign out") { confirmLogout() }
        root.addView(logoutButton)
        updateButton = actionButton("업데이트 확인") { checkForUpdate(interactive = true) }
        root.addView(updateButton)

        return ScrollView(this).apply { addView(root) }
    }

    private fun startDeviceLogin() {
        setBusy("Requesting sign-in code…")
        executor.execute {
            try {
                val client = CodexAuthClient()
                val code = client.requestDeviceCode()
                pendingDeviceCode = code
                runOnUiThread {
                    codeText.text = code.userCode
                    codePanel.visibility = View.VISIBLE
                    statusText.text = "Enter the code shown here in your browser"
                }

                val deadline = System.currentTimeMillis() + 15 * 60 * 1000L
                val pending = pollUntilAuthorized(
                    deadlineMillis = deadline,
                    intervalMillis = code.intervalSeconds * 1000L,
                    onUnknownHost = {
                        if (!destroyed) runOnUiThread {
                            statusText.text = "Waiting for network… Authorization will resume automatically."
                        }
                    },
                ) {
                    client.pollDeviceCode(code)
                }
                if (pending == null) error("The code expired. Try again.")
                val tokens = client.exchangeCode(pending)
                SecureTokenStore(this).save(tokens)
                if (!destroyed) {
                    runOnUiThread {
                        pendingDeviceCode = null
                        codePanel.visibility = View.GONE
                        statusText.text = "Signed in. Refreshing usage…"
                        updatePromotionButton()
                        UsageBackupJobService.schedule(this)
                        refreshNow()
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (error: Throwable) {
                if (!destroyed) runOnUiThread {
                    pendingDeviceCode = null
                    codePanel.visibility = View.GONE
                    setBusy(error.message?.take(160) ?: "Could not sign in", busy = false)
                }
            }
        }
    }

    private fun copyDeviceCode() {
        val code = pendingDeviceCode ?: return
        val clip = ClipData.newPlainText("ChatGPT device code", code.userCode)
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "인증 코드를 복사했습니다", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkForUpdate(interactive: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true
        updateButton.isEnabled = false
        val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        updateExecutor.execute {
            val result = runCatching { GitHubUpdate.find(currentVersion) }
            runOnUiThread {
                if (destroyed || isFinishing) return@runOnUiThread
                checkingUpdate = false
                updateButton.isEnabled = true
                val update = result.getOrNull()
                if (update != null) {
                    AlertDialog.Builder(this)
                        .setTitle("새 버전 ${update.version}")
                        .setMessage("GitHub에서 APK를 다운로드한 뒤 Android 설치 화면에서 업데이트할 수 있습니다.")
                        .setNegativeButton("나중에", null)
                        .setPositiveButton("APK 다운로드") { _, _ ->
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)))
                        }
                        .show()
                } else if (interactive) {
                    val message = if (result.isSuccess) "설치 가능한 새 버전이 없습니다"
                        else "업데이트를 확인할 수 없습니다"
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openDeviceLogin(code: DeviceCode) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUrl)))
    }

    private fun refreshNow() {
        setBusy("Refreshing…")
        RefreshCoordinator.refresh(this) { result ->
            when (result) {
                is RefreshResult.Success -> render(result.snapshot)
                is RefreshResult.Error -> statusText.text = result.message
            }
            setButtonsEnabled(true)
        }
    }

    private fun render(snapshot: UsageSnapshot?) {
        val tokens = SecureTokenStore(this).load()
        val signedIn = tokens != null
        loginButton.visibility = if (signedIn) View.GONE else View.VISIBLE
        logoutButton.visibility = if (signedIn) View.VISIBLE else View.GONE
        refreshButton.isEnabled = signedIn
        statusText.text = tokens?.signedInText() ?: "Sign in with ChatGPT"
        if (snapshot == null) {
            primaryTitleText.text = "Current balance"
            percentText.text = "—"
            progress.progress = 0
            progress.contentDescription = "No current balance"
            resetText.text = "Resets —"
            updatedText.text = "Not updated yet"
            additionalContainer.removeAllViews()
            weeklyBalanceCard.visibility = View.GONE
            return
        }
        primaryTitleText.text = UsageText.balanceTitle(snapshot.primary.windowSeconds)
        percentText.text = "${snapshot.primary.remainingPercent}%"
        progress.progress = snapshot.primary.remainingPercent
        progress.contentDescription =
            "${primaryTitleText.text}, ${snapshot.primary.remainingPercent}% remaining"
        resetText.text = "Resets ${UsageText.resetDate(snapshot.primary.resetAtEpochSeconds)}"
        updatedText.text = "Updated ${UsageText.resetDate(snapshot.fetchedAtEpochMillis / 1000L)}"
        additionalContainer.removeAllViews()
        snapshot.secondary?.let { window ->
            weeklyBalanceCard.visibility = View.VISIBLE
            weeklyPercentText.text = "${window.remainingPercent}% remaining"
            weeklyProgress.progress = window.remainingPercent.coerceIn(0, 100)
            weeklyProgress.contentDescription = "Weekly balance, ${window.remainingPercent}% remaining"
            weeklyResetText.text = "Resets ${UsageText.resetDate(window.resetAtEpochSeconds)}"
        } ?: run {
            weeklyBalanceCard.visibility = View.GONE
        }
        snapshot.additionalLimits.forEach { limit ->
            additionalContainer.addView(spacer(14))
            additionalContainer.addView(
                bodyText(limit.name ?: UsageText.featureName(limit.feature), color(R.color.theme_accent)).apply {
                    textSize = 17f
                    setTypeface(typeface, Typeface.BOLD)
                },
            )
            limit.windows.sortedBy { it.windowSeconds ?: Long.MAX_VALUE }.forEach { window ->
                additionalContainer.addView(
                    bodyText(
                        "${UsageText.windowName(window.windowSeconds)}: ${window.remainingPercent}% left · " +
                            "resets ${UsageText.resetDate(window.resetAtEpochSeconds)}",
                        color(R.color.text_primary),
                    ),
                )
            }
        }
        snapshot.creditBalance?.let {
            additionalContainer.addView(bodyText("Credits: $it", color(R.color.text_primary)))
        }
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = getSystemService(StatusBarManager::class.java)
            manager.requestAddTileService(
                ComponentName(this, CodexUsageTileService::class.java),
                "Codex Usage",
                Icon.createWithResource(this, R.drawable.ic_stat_usage),
                mainExecutor,
            ) { result ->
                Toast.makeText(this, "Tile request result: $result", Toast.LENGTH_SHORT).show()
            }
        } else {
            val quickSettingsIntent = Intent("android.settings.QUICK_SETTINGS_SETTINGS")
            val fallback = Intent(Settings.ACTION_SETTINGS)
            runCatching { startActivity(quickSettingsIntent) }
                .onFailure { startActivity(fallback) }
            Toast.makeText(this, "Drag the Codex Usage tile into active tiles", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestWidget() {
        val manager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, CodexUsageWidgetProvider::class.java)
        if (manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)) {
            Toast.makeText(this, "Choose where to place the widget", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Add Codex Usage from your launcher's widget picker", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Sign out of Codex Usage?")
            .setMessage("OAuth tokens will be removed only from this phone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sign out") { _, _ ->
                UsageBackupJobService.cancel(this)
                NotificationHelper.cancelMonitor(this)
                SecureTokenStore(this).clear()
                UsageStore(this).clear()
                CodexUsageWidgetProvider.updateAll(this)
                render(null)
                statusText.text = "Signed out"
            }
            .show()
    }

    private fun requestNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 300)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 300 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            NotificationHelper.showMonitor(this)
        }
    }

    private fun openPromotionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        NotificationHelper.showMonitor(this)
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "Status bar percentage settings are unavailable", Toast.LENGTH_LONG).show()
            }
    }

    private fun updatePromotionButton() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        promotionButton?.visibility = if (SecureTokenStore(this).load() == null) View.GONE else View.VISIBLE
        val enabled = getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
        promotionButton?.text = if (enabled) {
            "Status bar percentage: enabled"
        } else {
            "Enable % in status bar"
        }
    }

    private fun setBusy(message: String, busy: Boolean = true) {
        statusText.text = message
        setButtonsEnabled(!busy)
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        loginButton.isEnabled = enabled
        refreshButton.isEnabled = enabled && SecureTokenStore(this).load() != null
    }

    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 30f
        setTextColor(color(R.color.text_primary))
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER_HORIZONTAL
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 20f
        setTextColor(color(R.color.text_primary))
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, 0, 0, dp(10))
    }

    private fun bodyText(text: String, color: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(color)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = GradientDrawable().apply {
            setColor(color(R.color.surface))
            cornerRadius = dp(16).toFloat()
        }
        elevation = dp(2).toFloat()
    }

    private fun actionButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(8) }
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun color(resourceId: Int): Int = getColor(resourceId)
}

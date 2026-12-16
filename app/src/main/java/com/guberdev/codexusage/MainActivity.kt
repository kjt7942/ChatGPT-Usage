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
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private lateinit var updateButton: Button
    private var checkingUpdate = false
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var chatGptBody: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var loginButton: Button
    private lateinit var refreshButton: Button
    private lateinit var logoutButton: Button
    private lateinit var codePanel: LinearLayout
    private lateinit var codeText: TextView
    private val feedBodies = mutableMapOf<UsageFeed, LinearLayout>()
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
        if (!hasUsageSource(this)) return
        RefreshCoordinator.refresh(this) { result ->
            if (destroyed) return@refresh
            renderFeeds()
            if (result is RefreshResult.Success) render(result.snapshot)
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasUsageSource(this)) {
            UsageBackupJobService.schedule(this)
            NotificationHelper.showMonitor(this)
        }
        updatePromotionButton()
        render(UsageStore(this).load())
        CodexUsageWidgetProvider.updateAll(this)
        renderFeeds()
        FeedWidgetProvider.updateAll(this)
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
                contentDescription = getString(R.string.icon_description)
                adjustViewBounds = true
            },
            LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        root.addView(title(getString(R.string.main_title)))
        root.addView(
            bodyText(getString(R.string.unofficial_app), color(R.color.text_secondary)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
        root.addView(
            bodyText(getString(R.string.current_version, installedVersion()), color(R.color.text_secondary)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
        root.addView(spacer(18))

        fun addFeedCard(feed: UsageFeed) {
            feedBodies[feed] = usageCard(root, getString(feed.titleId), feed.logoId)
        }
        addFeedCard(UsageFeed.CLAUDE)
        chatGptBody = usageCard(root, getString(R.string.widget_title), R.drawable.ic_chatgpt_blossom)
        statusText = bodyText(getString(R.string.sign_in), color(R.color.theme_accent))
        (chatGptBody.parent as LinearLayout).addView(statusText)
        addFeedCard(UsageFeed.ANTIGRAVITY)
        root.addView(spacer(14))
        root.addView(widgetSettingsCard())
        root.addView(spacer(14))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val settingsCard = card()
            settingsCard.addView(sectionTitle(getString(R.string.notification_settings)))
            promotionButton = Button(this).apply {
                setOnClickListener { openPromotionSettings() }
            }
            settingsCard.addView(promotionButton)
            settingsCard.addView(
                bodyText(
                    getString(R.string.promoted_help),
                    color(R.color.text_secondary),
                ),
            )
            root.addView(settingsCard)
            root.addView(spacer(14))
        }

        codePanel = card().apply { visibility = View.GONE }
        codePanel.addView(sectionTitle(getString(R.string.sign_in)))
        codePanel.addView(bodyText(getString(R.string.code_instruction), color(R.color.text_secondary)))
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
        codePanel.addView(actionButton(getString(R.string.copy_code)) { copyDeviceCode() })
        codePanel.addView(
            Button(this).apply {
                text = getString(R.string.open_auth)
                setOnClickListener {
                    pendingDeviceCode?.let { openDeviceLogin(it) }
                }
            },
        )
        root.addView(codePanel)
        root.addView(spacer(14))

        loginButton = actionButton(getString(R.string.sign_in)) { startDeviceLogin() }
        refreshButton = actionButton(getString(R.string.refresh_now)) { refreshNow() }
        root.addView(loginButton)
        root.addView(refreshButton)
        root.addView(actionButton(getString(R.string.add_tile)) { requestTile() })
        root.addView(actionButton("Add Home screen widget") { requestWidget(CodexUsageWidgetProvider::class.java) })
        root.addView(actionButton(getString(R.string.all_add_widget)) {
            requestWidget(AllUsageWidgetProvider::class.java)
        })
        UsageFeed.values().forEach { feed ->
            val name = getString(feed.titleId)
            root.addView(actionButton(getString(R.string.feed_set_url, name)) { editFeedUrl(feed) })
            root.addView(actionButton(getString(R.string.feed_add_widget, name)) {
                requestWidget(FeedWidgetProvider.providerClass(feed))
            })
        }
        logoutButton = actionButton(getString(R.string.sign_out)) { confirmLogout() }
        root.addView(logoutButton)
        updateButton = actionButton(getString(R.string.check_update)) { checkForUpdate(interactive = true) }
        root.addView(updateButton)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            root.addView(actionButton(getString(R.string.app_language)) {
                startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:$packageName")))
            })
        }

        return ScrollView(this).apply { addView(root) }
    }

    private fun widgetSettingsCard(): LinearLayout {
        val settings = WidgetSettings(this)
        val container = card()
        container.addView(sectionTitle(getString(R.string.widget_screen_settings)))
        fun addToggle(labelId: Int, checked: Boolean, save: (Boolean) -> Unit) {
            container.addView(
                Switch(this).apply {
                    text = getString(labelId)
                    textSize = 16f
                    setTextColor(color(R.color.text_primary))
                    minHeight = dp(48)
                    isChecked = checked
                    setOnCheckedChangeListener { _, value ->
                        save(value)
                        CodexUsageWidgetProvider.updateAll(this@MainActivity)
                        FeedWidgetProvider.updateAll(this@MainActivity)
                    }
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
        addToggle(R.string.pace_line_label, settings.paceLine) { settings.paceLine = it }
        addToggle(R.string.pace_text_label, settings.paceText) { settings.paceText = it }
        container.addView(bodyText(getString(R.string.pace_help), color(R.color.text_secondary)))
        return container
    }

    private fun startDeviceLogin() {
        setBusy(getString(R.string.request_code))
        executor.execute {
            try {
                val client = CodexAuthClient()
                val code = client.requestDeviceCode()
                pendingDeviceCode = code
                runOnUiThread {
                    codeText.text = code.userCode
                    codePanel.visibility = View.VISIBLE
                    statusText.text = getString(R.string.enter_code)
                }

                val deadline = System.currentTimeMillis() + 15 * 60 * 1000L
                val pending = pollUntilAuthorized(
                    deadlineMillis = deadline,
                    intervalMillis = code.intervalSeconds * 1000L,
                    onUnknownHost = {
                        if (!destroyed) runOnUiThread {
                            statusText.text = getString(R.string.waiting_network)
                        }
                    },
                ) {
                    client.pollDeviceCode(code)
                }
                if (pending == null) error(getString(R.string.code_expired))
                val tokens = client.exchangeCode(pending)
                SecureTokenStore(this).save(tokens)
                if (!destroyed) {
                    runOnUiThread {
                        pendingDeviceCode = null
                        codePanel.visibility = View.GONE
                        statusText.text = getString(R.string.signed_in_refreshing)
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
                    setBusy(error.message?.take(160) ?: getString(R.string.sign_in_error), busy = false)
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
            Toast.makeText(this, getString(R.string.code_copied), Toast.LENGTH_SHORT).show()
        }
    }

    private fun installedVersion(): String =
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private fun checkForUpdate(interactive: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true
        updateButton.isEnabled = false
        val currentVersion = installedVersion()
        updateExecutor.execute {
            val result = runCatching { GitHubUpdate.find(currentVersion) }
            runOnUiThread {
                if (destroyed || isFinishing) return@runOnUiThread
                checkingUpdate = false
                updateButton.isEnabled = true
                val update = result.getOrNull()
                if (update != null) {
                    AlertDialog.Builder(this)
                        .setTitle(getString(R.string.new_version, update.version))
                        .setMessage("GitHub에서 APK를 다운로드한 뒤 Android 설치 화면에서 업데이트할 수 있습니다.")
                        .setNegativeButton(getString(R.string.later), null)
                        .setPositiveButton(getString(R.string.download_apk)) { _, _ ->
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)))
                        }
                        .show()
                } else if (interactive) {
                    val message = if (result.isSuccess) getString(R.string.no_update)
                        else getString(R.string.update_error)
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openDeviceLogin(code: DeviceCode) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUrl)))
    }

    private fun refreshNow() {
        setBusy(getString(R.string.refreshing))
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
        statusText.text = if (tokens == null) getString(R.string.sign_in) else {
            runCatching { JwtClaims.parse(tokens.idToken).email }.getOrNull()?.let { getString(R.string.signed_in_email, it) }
                ?: getString(R.string.signed_in)
        }
        chatGptBody.removeAllViews()
        if (snapshot == null) {
            chatGptBody.addView(bodyText(getString(R.string.not_updated), color(R.color.text_secondary)))
            return
        }
        listOfNotNull(snapshot.primary, snapshot.secondary)
            .sortedBy { it.windowSeconds ?: Long.MAX_VALUE }
            .forEach { addUsageRow(chatGptBody, periodName(it.windowSeconds), it) }
        snapshot.additionalLimits.forEach { limit ->
            chatGptBody.addView(groupTitle(limit.name ?: UsageText.featureName(limit.feature)))
            limit.windows.sortedBy { it.windowSeconds ?: Long.MAX_VALUE }
                .forEach { addUsageRow(chatGptBody, periodName(it.windowSeconds), it) }
        }
        snapshot.creditBalance?.let {
            chatGptBody.addView(bodyText(getString(R.string.credits, it), color(R.color.text_primary)))
        }
        addUpdatedAt(chatGptBody, snapshot.fetchedAtEpochMillis / 1000L)
    }

    /** Adds a titled card to the screen and returns the container for its usage rows. */
    private fun usageCard(root: LinearLayout, name: String, logoId: Int): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val container = card()
        container.addView(
            sectionTitle(name).apply {
                val logo = getDrawable(logoId)?.apply { setBounds(0, 0, dp(28), dp(28)) }
                setCompoundDrawablesRelative(logo, null, null, null)
                compoundDrawablePadding = dp(10)
                gravity = Gravity.CENTER_VERTICAL
            },
        )
        container.addView(body)
        root.addView(
            container,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) },
        )
        return body
    }

    private fun addUsageRow(body: LinearLayout, label: String, window: UsageWindow?) {
        val remaining = window?.remainingPercent?.coerceIn(0, 100)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        header.addView(
            bodyText(label, color(R.color.text_primary)),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            bodyText(remaining?.let { getString(R.string.remaining, it) } ?: "—", color(R.color.theme_accent)).apply {
                textSize = 20f
                setTypeface(typeface, Typeface.BOLD)
            },
        )
        body.addView(header)
        body.addView(
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = remaining ?: 0
                progressTintList = ColorStateList.valueOf(color(R.color.theme_accent))
                progressBackgroundTintList = ColorStateList.valueOf(color(R.color.screen_background))
                contentDescription = remaining?.let { getString(R.string.balance_desc, label, it) }
                    ?: getString(R.string.balance_unavailable)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(12)),
        )
        body.addView(
            bodyText(
                window?.resetAtEpochSeconds?.let { getString(R.string.reset_at, UsageText.resetDate(it)) }
                    ?: getString(R.string.reset_empty),
                color(R.color.text_secondary),
            ),
        )
    }

    private fun groupTitle(name: String): TextView = bodyText(name, color(R.color.theme_accent)).apply {
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(12), 0, 0)
    }

    private fun addUpdatedAt(body: LinearLayout, epochSeconds: Long) {
        body.addView(
            bodyText(getString(R.string.updated_at, UsageText.resetDate(epochSeconds)), color(R.color.text_secondary)),
        )
    }

    private fun periodName(seconds: Long?): String = when (val name = UsageText.windowName(seconds)) {
        "Daily" -> getString(R.string.period_daily)
        "Weekly" -> getString(R.string.period_weekly)
        "Monthly" -> getString(R.string.period_monthly)
        "Limit" -> getString(R.string.period_limit)
        else -> getString(R.string.period_hours, name.removeSuffix("h").toInt())
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = getSystemService(StatusBarManager::class.java)
            manager.requestAddTileService(
                ComponentName(this, CodexUsageTileService::class.java),
                getString(R.string.tile_name),
                Icon.createWithResource(this, R.drawable.ic_stat_usage),
                mainExecutor,
            ) { result ->
                Toast.makeText(this, getString(R.string.tile_result, result), Toast.LENGTH_SHORT).show()
            }
        } else {
            val quickSettingsIntent = Intent("android.settings.QUICK_SETTINGS_SETTINGS")
            val fallback = Intent(Settings.ACTION_SETTINGS)
            runCatching { startActivity(quickSettingsIntent) }
                .onFailure { startActivity(fallback) }
            Toast.makeText(this, "Drag the Codex Usage tile into active tiles", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestWidget(providerClass: Class<*>) {
        val manager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, providerClass)
        if (manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)) {
            Toast.makeText(this, getString(R.string.widget_choose), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Add Codex Usage from your launcher's widget picker", Toast.LENGTH_LONG).show()
        }
    }

    private fun editFeedUrl(feed: UsageFeed) {
        val store = FeedStore(this, feed)
        val input = EditText(this).apply {
            setText(store.url.orEmpty())
            hint = "https://"
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.feed_set_url, getString(feed.titleId)))
            .setMessage(getString(R.string.feed_url_help))
            .setView(input)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty() && !FeedStore.isValidUrl(value)) {
                    Toast.makeText(this, getString(R.string.feed_url_invalid), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                store.url = value.ifEmpty { null }
                renderFeeds()
                FeedWidgetProvider.updateAll(this)
                if (hasUsageSource(this)) {
                    UsageBackupJobService.schedule(this)
                    RefreshCoordinator.refresh(this) { if (!destroyed) renderFeeds() }
                } else {
                    UsageBackupJobService.cancel(this)
                }
            }
            .show()
    }

    private fun renderFeeds() {
        val now = System.currentTimeMillis() / 1_000
        feedBodies.forEach { (feed, body) ->
            body.removeAllViews()
            val store = FeedStore(this, feed)
            val snapshot = store.load()
            if (snapshot == null) {
                val message = if (store.url == null) {
                    getString(R.string.feed_set_url, getString(feed.titleId))
                } else {
                    getString(R.string.feed_waiting)
                }
                body.addView(bodyText(message, color(R.color.text_secondary)))
                return@forEach
            }
            snapshot.groups.forEach { group ->
                group.name?.let { body.addView(groupTitle(it)) }
                addUsageRow(body, periodName(WidgetDisplay.FIVE_HOURS), UsageFeedParser.current(group.fiveHour, now))
                addUsageRow(body, periodName(WidgetDisplay.WEEK), UsageFeedParser.current(group.week, now))
            }
            addUpdatedAt(body, snapshot.updatedAtEpochSeconds)
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Sign out of Codex Usage?")
            .setMessage("OAuth tokens will be removed only from this phone.")
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.sign_out)) { _, _ ->
                if (UsageFeed.values().all { FeedStore(this, it).url == null }) UsageBackupJobService.cancel(this)
                NotificationHelper.cancelMonitor(this)
                SecureTokenStore(this).clear()
                UsageStore(this).clear()
                CodexUsageWidgetProvider.updateAll(this)
                render(null)
                statusText.text = getString(R.string.signed_out)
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
                Toast.makeText(this, getString(R.string.promotion_unavailable), Toast.LENGTH_LONG).show()
            }
    }

    private fun updatePromotionButton() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        promotionButton?.visibility = if (SecureTokenStore(this).load() == null) View.GONE else View.VISIBLE
        val enabled = getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
        promotionButton?.text = if (enabled) {
            getString(R.string.promotion_enabled)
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

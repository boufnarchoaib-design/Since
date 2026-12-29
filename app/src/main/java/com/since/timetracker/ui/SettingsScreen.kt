package com.since.timetracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.since.timetracker.BuildConfig
import com.since.timetracker.R
import com.since.timetracker.data.AppLockConfig
import com.since.timetracker.data.DateMath
import com.since.timetracker.data.DisplayConfig
import com.since.timetracker.data.IslandConfig
import com.since.timetracker.data.Moment
import com.since.timetracker.data.NotifConfig
import com.since.timetracker.data.PrivacyConfig
import com.since.timetracker.data.ThemeMode
import com.since.timetracker.data.tr
import com.since.timetracker.lockscreen.LockScreenUpdater
import com.since.timetracker.ui.theme.SinceTheme

/** The pages of Settings. [MENU] lists the others in this order. */
enum class SettingsPage(val icon: String, private val english: String) {
    MENU("", "Settings"),
    APPEARANCE("🎨", "Appearance"),
    ISLAND("🏝️", "Floating island"),
    LOCK_SCREEN("📱", "Lock screen and reminders"),
    SECURITY("🔒", "Security and privacy"),
    BACKUP("💾", "Backup and sharing"),
    ABOUT("ℹ️", "About and updates");

    val title: String get() = tr(english)
}

@Composable
fun SettingsScreen(
    page: SettingsPage,
    onPageChange: (SettingsPage) -> Unit,
    automaticBackup: Boolean,
    themeMode: ThemeMode,
    appLock: AppLockConfig,
    canUseBiometric: Boolean,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleHideNotifDetails: (Boolean) -> Unit,
    lockScreenDates: List<Moment>,
    lockNotification: Boolean,
    onLockNotificationChange: (Boolean) -> Unit,
    island: IslandConfig,
    islandDate: Moment?,
    onIslandChange: (IslandConfig) -> Unit,
    onChangePin: () -> Unit,
    onSecurityQuestions: () -> Unit,
    privacy: PrivacyConfig,
    onPrivacyChange: (PrivacyConfig) -> Unit,
    display: DisplayConfig,
    onDisplayChange: (DisplayConfig) -> Unit,
    reminderDefaults: NotifConfig,
    onSaveSettingsFile: () -> Unit,
    onShareSettings: () -> Unit,
    onImportSettings: () -> Unit,
    onBack: () -> Unit,
    onCopyBackup: () -> Unit,
    onExportFile: () -> Unit,
    onImportFile: () -> Unit,
    onRestoreText: (String) -> Unit,
    backup: @Composable () -> Unit,
    language: @Composable () -> Unit,
    updates: @Composable () -> Unit = {},
    debugTools: @Composable () -> Unit = {}
) {
    // System back goes to the menu first, like the arrow
    val goBack = { if (page == SettingsPage.MENU) onBack() else onPageChange(SettingsPage.MENU) }
    BackHandler(onBack = goBack)
    val c = SinceTheme.colors
    var pasteText by remember { mutableStateOf("") }

    ScreenSlide(page, key = { it.name }, depth = { if (it == SettingsPage.MENU) 0 else 1 }) { shown ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 48.dp)
        ) {
            Spacer(Modifier.height(14.dp))
            SinceTopBar(shown.title, goBack)
            Spacer(Modifier.height(18.dp))

            when (shown) {
                SettingsPage.MENU -> SettingsMenu(
                    subtitle = {
                        when (it) {
                            SettingsPage.MENU -> ""
                            SettingsPage.APPEARANCE -> tr("Theme and language")
                            SettingsPage.ISLAND ->
                                if (islandDate == null) tr("Off") else tr("On for {0}", islandDate.title)
                            SettingsPage.LOCK_SCREEN ->
                                tr("{0} of {1} dates chosen", lockScreenDates.size, LockScreenUpdater.MAX_DATES)
                            SettingsPage.SECURITY ->
                                if (appLock.enabled) tr("App lock is on") else tr("App lock is off")
                            SettingsPage.BACKUP ->
                                if (automaticBackup) tr("Automatic backup is on") else tr("Automatic backup is off")
                            SettingsPage.ABOUT -> tr("Version {0}", BuildConfig.VERSION_NAME)
                        }
                    },
                    onOpen = onPageChange
                )

                SettingsPage.APPEARANCE -> {
                    SincePane(title = tr("Theme")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                Chip(
                                    label = mode.label,
                                    selected = themeMode == mode,
                                    onClick = { onThemeChange(mode) }
                                )
                            }
                        }
                    }
                    language()
                }

                SettingsPage.ISLAND -> IslandPane(island, islandDate, privacy, onIslandChange)

                SettingsPage.LOCK_SCREEN -> {
                    SincePane(title = tr("Lock screen")) {
                        Text(
                            text = if (lockScreenDates.isEmpty()) {
                                tr("No dates chosen. Open a date and turn on Show on lock screen.")
                            } else {
                                lockScreenDates.joinToString("\n") {
                                    val hidden = it.isPrivate && privacy.hideOnLockScreen
                                    "${it.icon} ${it.title}" + if (hidden) " " + tr("(private, hidden)") else ""
                                }
                            },
                            color = c.text,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        LockScreenOptions(lockNotification, onLockNotificationChange)
                    }

                    val sample = remember(lockScreenDates) {
                        lockScreenDates.firstOrNull()
                            ?: Moment(title = tr("Trip to Rome"), date = DateMath.dateAfterDays(DateMath.today().toIso(), -432).toIso(), icon = "✈️")
                    }
                    DisplayPanes(
                        display = display,
                        sample = sample,
                        hideDetails = appLock.enabled && appLock.hideNotifDetails,
                        onChange = onDisplayChange,
                        footnote = tr("Dates with their own look, set on the date\u2019s page, don\u2019t follow these.")
                    )
                }

                SettingsPage.SECURITY -> {
                    SincePane(title = tr("App lock")) {
                        SinceSwitchRow(
                            title = tr("Require lock to open Since"),
                            subtitle = if (canUseBiometric) tr("Protect your dates with a 4-digit PIN or fingerprint")
                            else tr("Protect your dates with a 4-digit PIN"),
                            checked = appLock.enabled,
                            onCheckedChange = onToggleAppLock
                        )
                        if (appLock.enabled) {
                            if (canUseBiometric) {
                                Spacer(Modifier.height(6.dp))
                                HorizontalDivider(color = c.border)
                                Spacer(Modifier.height(6.dp))
                                SinceSwitchRow(
                                    title = tr("Use fingerprint / biometrics"),
                                    checked = appLock.useBiometric,
                                    onCheckedChange = onToggleBiometric
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = c.border)
                            Spacer(Modifier.height(6.dp))
                            SinceSwitchRow(
                                title = tr("Hide details in notifications"),
                                subtitle = tr("Also hides titles in widgets and on the lock screen"),
                                checked = appLock.hideNotifDetails,
                                onCheckedChange = onToggleHideNotifDetails
                            )
                            Spacer(Modifier.height(10.dp))
                            SinceButton(
                                text = if (appLock.hasPin) tr("Change 4-digit PIN") else tr("Set 4-digit PIN"),
                                compact = true,
                                onClick = onChangePin
                            )
                            if (appLock.hasPin) {
                                Spacer(Modifier.height(8.dp))
                                SinceButton(
                                    text = if (appLock.questions.isEmpty()) tr("Set security questions") else tr("Change security questions"),
                                    compact = true,
                                    onClick = onSecurityQuestions
                                )
                                if (appLock.questions.isEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(tr("Lets you reset a forgotten PIN."), color = c.muted, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    SincePane(title = tr("Private dates")) {
                        Text(
                            text = tr("Mark a date as private on its page. Choose where private dates are hidden."),
                            color = c.muted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        SinceSwitchRow(
                            title = tr("Home screen widget and island"),
                            checked = privacy.hideInWidget,
                            onCheckedChange = { onPrivacyChange(privacy.copy(hideInWidget = it)) }
                        )
                        SinceSwitchRow(
                            title = tr("Lock screen"),
                            checked = privacy.hideOnLockScreen,
                            onCheckedChange = { onPrivacyChange(privacy.copy(hideOnLockScreen = it)) }
                        )
                        SinceSwitchRow(
                            title = tr("Notifications"),
                            subtitle = tr("Reminders still arrive, without the title or message"),
                            checked = privacy.hideInNotifications,
                            onCheckedChange = { onPrivacyChange(privacy.copy(hideInNotifications = it)) }
                        )
                    }
                }

                SettingsPage.BACKUP -> {
                    backup()

                    SincePane(title = tr("Export")) {
                        Text(
                            text = tr("Save all dates, custom milestones, journal notes and settings as JSON. Photos are only included in the downloaded file, not in copied text."),
                            color = c.text,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SinceButton(
                                text = tr("Copy backup"),
                                compact = true,
                                onClick = onCopyBackup,
                                modifier = Modifier.weight(1f)
                            )
                            SinceButton(
                                text = tr("Download .json"),
                                compact = true,
                                onClick = onExportFile,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    SincePane(title = tr("Restore")) {
                        Text(
                            text = tr("Import a backup file or paste backup text below. Existing entries with the same id are updated."),
                            color = c.text,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        SinceButton(text = tr("Import .json"), compact = true, onClick = onImportFile)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = pasteText,
                            onValueChange = { pasteText = it },
                            placeholder = { Text(tr("Paste backup here")) },
                            minLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            colors = sinceTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        SinceButton(
                            text = tr("Restore text"),
                            primary = true,
                            onClick = { onRestoreText(pasteText) }
                        )
                    }

                    SincePane(title = tr("Share settings")) {
                        Text(
                            text = tr("A file with your theme, sorting, display choices and reminder settings for new dates. It never contains your dates, PIN or security answers."),
                            color = c.text,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr("New dates start with: {0}", reminderDefaults.summary()),
                            color = c.muted,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SinceButton(text = tr("Share"), compact = true, onClick = onShareSettings, modifier = Modifier.weight(1f))
                            SinceButton(text = tr("Save file"), compact = true, onClick = onSaveSettingsFile, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        SinceButton(text = tr("Import settings"), compact = true, onClick = onImportSettings)
                    }
                }

                SettingsPage.ABOUT -> {
                    updates()

                    SincePane(title = tr("Privacy")) {
                        Text(
                            text = tr("Your dates stay on this device. No account, no tracking. Since only goes online to check for updates."),
                            color = c.text,
                            fontSize = 14.sp
                        )
                    }

                    SincePane(title = tr("Credits")) {
                        Text(text = tr("Made by ch-b_dev"), color = c.text, fontSize = 14.sp)
                    }
                    debugTools()
                }
            }
        }
    }
}

@Composable
private fun SettingsMenu(subtitle: (SettingsPage) -> String, onOpen: (SettingsPage) -> Unit) {
    val c = SinceTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.border, shape)
    ) {
        val pages = SettingsPage.entries.filter { it != SettingsPage.MENU }
        pages.forEachIndexed { index, page ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(page) }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.bg2)
                        .border(1.dp, c.border, RoundedCornerShape(14.dp))
                ) { Text(page.icon, fontSize = 20.sp) }
                Column(Modifier.weight(1f)) {
                    Text(page.title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = subtitle(page),
                        color = c.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = c.muted,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (index < pages.lastIndex) {
                HorizontalDivider(color = c.border, modifier = Modifier.padding(start = 72.dp))
            }
        }
    }
}

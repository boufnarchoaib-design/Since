package com.since.timetracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.since.timetracker.backup.AutoBackup
import com.since.timetracker.backup.BackupStatus
import com.since.timetracker.data.DateMath
import com.since.timetracker.data.tr
import com.since.timetracker.ui.theme.SinceTheme

@Composable
fun BackupPane(
    status: BackupStatus,
    busy: Boolean,
    onChooseFolder: () -> Unit,
    onBackUpNow: () -> Unit,
    onTurnOff: () -> Unit
) {
    val c = SinceTheme.colors
    SincePane(title = tr("Automatic backup")) {
        SinceSwitchRow(
            title = tr("Back up every week"),
            subtitle = tr("Saves to a folder you choose and keeps the newest {0} files", AutoBackup.KEEP),
            checked = status.enabled,
            onCheckedChange = { if (it) onChooseFolder() else onTurnOff() }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = tr("Files include your photos and private dates, and are not encrypted. A folder that syncs to the cloud also protects you if you lose the phone."),
            color = c.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        if (status.enabled) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = when {
                    busy -> tr("Backing up\u2026")
                    status.failed -> tr("The last backup failed. Choose the folder again.")
                    status.lastSuccess == 0L -> tr("No backup yet")
                    else -> tr("Last backup: {0}", DateMath.formatTimestamp(status.lastSuccess))
                },
                color = if (status.failed && !busy) c.danger else c.text,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SinceButton(
                    text = tr("Back up now"),
                    compact = true,
                    onClick = { if (!busy) onBackUpNow() },
                    modifier = Modifier.weight(1f)
                )
                SinceButton(
                    text = tr("Change folder"),
                    compact = true,
                    onClick = { if (!busy) onChooseFolder() },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** [onOpen] is null on Android 12 and older, where apps can't have their own language. */
@Composable
fun LanguagePane(onOpen: (() -> Unit)?) {
    val c = SinceTheme.colors
    SincePane(title = tr("Language")) {
        Text(
            text = tr("English and Arabic. Since uses your phone\u2019s language."),
            color = c.text,
            fontSize = 14.sp
        )
        if (onOpen != null) {
            Spacer(Modifier.height(10.dp))
            SinceButton(text = tr("Choose a language for Since"), compact = true, onClick = onOpen)
        }
    }
}

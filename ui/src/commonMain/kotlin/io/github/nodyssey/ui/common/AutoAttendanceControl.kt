package io.github.nodyssey.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.attendance.AttendanceOutcome
import io.github.nodyssey.data.attendance.AttendanceOwner
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.attendance_auto_choose
import io.github.nodyssey.ui.resources.attendance_auto_fixed
import io.github.nodyssey.ui.resources.attendance_auto_hint
import io.github.nodyssey.ui.resources.attendance_auto_off
import io.github.nodyssey.ui.resources.attendance_auto_random
import io.github.nodyssey.ui.resources.attendance_auto_title
import io.github.nodyssey.ui.resources.attendance_login
import io.github.nodyssey.ui.resources.attendance_refused
import io.github.nodyssey.ui.resources.attendance_unconfirmed
import io.github.nodyssey.ui.resources.attendance_unknown
import io.github.nodyssey.ui.resources.attendance_verification
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.GroupedListItemSwitch
import org.jetbrains.compose.resources.stringResource

/** OFF is the absence of consent. Opening or dismissing the chooser never saves a mode. */
@Composable
internal fun AutoAttendanceControl(owner: AttendanceOwner, mode: AttendanceMode?, onSet: (AttendanceOwner, AttendanceMode?) -> Unit) {
    var choosing by remember(owner) { mutableStateOf(false) }
    GroupedListItem(
        first = true,
        last = true,
        checked = mode != null,
        onCheckedChange = { enable -> if (enable) choosing = true else onSet(owner, null) },
        headlineContent = { Text(stringResource(Res.string.attendance_auto_title)) },
        supportingContent = {
            Text(
                stringResource(
                    when (mode) {
                        null -> Res.string.attendance_auto_off
                        AttendanceMode.FIXED_FIVE -> Res.string.attendance_auto_fixed
                        AttendanceMode.RANDOM -> Res.string.attendance_auto_random
                    },
                ),
            )
        },
        trailingContent = { GroupedListItemSwitch(checked = mode != null) },
    )
    if (choosing) {
        AttendanceModeDialog(
            title = stringResource(Res.string.attendance_auto_choose),
            hint = stringResource(Res.string.attendance_auto_hint),
            onPick = { choice ->
                choosing = false
                onSet(owner, choice)
            },
            onDismiss = { choosing = false },
        )
    }
}

internal fun AttendanceOutcome?.problemLabel() = when (this) {
    AttendanceOutcome.UNKNOWN -> Res.string.attendance_unknown
    AttendanceOutcome.UNCONFIRMED -> Res.string.attendance_unconfirmed
    AttendanceOutcome.REFUSED -> Res.string.attendance_refused
    AttendanceOutcome.VERIFICATION_REQUIRED -> Res.string.attendance_verification
    AttendanceOutcome.LOGIN_REQUIRED -> Res.string.attendance_login
    else -> null
}

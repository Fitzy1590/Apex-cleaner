package com.fitzy.apexcleaner.ui.theme

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

val SwitchOn = Color(0xFF10B981)

/** Coloured toggle: green when on, grey when off. Same signature as Switch for the common calls. */
@Composable
fun ApexSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Switch(
        checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = SwitchOn, checkedThumbColor = Color.White, checkedBorderColor = SwitchOn,
            uncheckedTrackColor = Color(0xFF2A3242), uncheckedThumbColor = Color(0xFF8D97AB), uncheckedBorderColor = Color(0xFF2A3242),
        ),
    )

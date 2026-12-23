package com.vaultspec.drive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The one primary action: a teal pill, as on the web. */
@Composable
fun PrimaryButton(label: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, tall: Boolean = false, enabled: Boolean = true) {
    Row(
        modifier.heightIn(min = if (tall) 56.dp else 48.dp).alpha(if (enabled) 1f else 0.45f).clip(Pill).background(ActionGradient)
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (tall) 22.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(Space.sm)) }
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(label: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val p = Palette
    val ink = if (danger) p.danger else p.text
    Row(modifier.heightIn(min = 48.dp).clip(Pill).background(p.raised).border(1.dp, if (danger) p.danger.copy(alpha = 0.4f) else p.outline, Pill)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) { Icon(icon, null, Modifier.size(16.dp), tint = ink); Spacer(Modifier.width(Space.sm)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
    }
}

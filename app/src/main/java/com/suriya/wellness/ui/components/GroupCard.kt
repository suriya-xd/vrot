package com.suriya.wellness.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The app's one card style: a tonal surface that groups rows or a single block of content. */
@Composable
fun GroupCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val shape = MaterialTheme.shapes.extraLarge
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    }
}

/** A [GroupCard] of rows, with room so the first and last row clear the rounded corners. */
@Composable
fun GroupList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GroupCard(modifier) { Column(Modifier.padding(vertical = 8.dp), content = content) }
}

/** A list row for use inside [GroupList]: transparent, so the card's tone shows through. */
@Composable
fun GroupItem(
    headline: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = if (onClick != null) modifier.clickable(role = Role.Button, onClick = onClick) else modifier,
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = supporting,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(headline) }
}

/** Two or more short lines under a row's headline; nulls are skipped. */
@Composable
fun SupportingLines(vararg lines: String?) {
    Column { lines.filterNotNull().forEach { Text(it) } }
}

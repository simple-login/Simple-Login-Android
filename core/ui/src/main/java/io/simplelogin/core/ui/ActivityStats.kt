package io.simplelogin.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.simplelogin.core.designsystem.theme.SimpleLoginTheme
import io.simplelogin.core.designsystem.theme.SlColor
import io.simplelogin.core.designsystem.theme.Spacing

@Preview(showBackground = true)
@Preview(showBackground = true, widthDp = 320, fontScale = 2f)
@Composable
private fun ActivityStatsPreview() {
    SimpleLoginTheme(dynamicColor = false) {
        ActivityStats(
            showLabel = true,
            forward = 12,
            reply = 4,
            block = 2
        )
    }
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun ActivityStatsCompactPreview() {
    SimpleLoginTheme(dynamicColor = false) {
        ActivityStats(
            showLabel = false,
            forward = 12,
            reply = 4,
            block = 2,
        )
    }
}

@Composable
fun ActivityStats(
    modifier: Modifier = Modifier,
    showLabel: Boolean,
    forward: Int,
    reply: Int,
    block: Int
) {
    val total = forward + reply + block

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(Spacing.medium)
    ) {
        StatItem(
            showLabel = true,
            title = stringResource(R.string.total),
            titleColor = MaterialTheme.colorScheme.secondary,
            value = total
        )

        Divider()

        StatItem(
            icon = Icons.AutoMirrored.Filled.Send,
            showLabel = showLabel,
            title = stringResource(R.string.forward),
            titleColor = SlColor.Green,
            value = forward
        )

        Divider()

        StatItem(
            icon = Icons.AutoMirrored.Filled.Reply,
            showLabel = showLabel,
            title = stringResource(R.string.reply),
            titleColor = SlColor.Blue,
            value = reply
        )

        Divider()

        StatItem(
            icon = Icons.Default.Block,
            showLabel = showLabel,
            title = stringResource(R.string.block),
            titleColor = SlColor.Red,
            value = block
        )
    }
}

@Composable
private fun Divider() {
    VerticalDivider(
        modifier = Modifier
            .padding(start = Spacing.small, end = Spacing.medium)
            .height(24.dp)
    )
}

@Composable
private fun StatItem(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    showLabel: Boolean,
    title: String,
    titleColor: Color,
    value: Int
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.small)
            ) {
                icon?.let {
                    Icon(
                        modifier = Modifier.size(LocalTextStyle.current.fontSize.value.dp),
                        imageVector = icon,
                        tint = titleColor,
                        contentDescription = null
                    )
                }

                if (showLabel) {
                    Text(
                        text = "$title:",
                        color = titleColor,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Text(
                text = "$value",
                fontWeight = FontWeight.Bold
            )
        }
    }
}

package io.simplelogin.feature.aliaslist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import io.simplelogin.core.designsystem.IconContent
import io.simplelogin.core.designsystem.theme.SlColor
import io.simplelogin.core.designsystem.theme.Spacing
import io.simplelogin.core.model.api.Stats

@Composable
@Preview(device = "id:pixel_5")
private fun Preview() {
    StatsGrid(
        modifier = Modifier.padding(Spacing.regular),
        stats = Stats(
            aliasCount = 12,
            forwardCount = 34,
            replyCount = 56,
            blockCount = 78
        )
    )
}

@Composable
internal fun StatsGrid(
    modifier: Modifier = Modifier,
    stats: Stats
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.medium)
    ) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            StatsCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = stringResource(R.string.all_aliases),
                description = stringResource(R.string.all_time),
                value = stats.aliasCount,
                icon = IconContent.ImageVectorContent(Icons.Default.AlternateEmail),
                tintColor = LocalContentColor.current
            )

            StatsCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = stringResource(R.string.replies_send),
                description = stringResource(R.string.last_14_days),
                value = stats.replyCount,
                icon = IconContent.ImageVectorContent(Icons.AutoMirrored.Filled.Reply),
                tintColor = SlColor.Blue
            )
        }

        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            StatsCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = stringResource(R.string.forward),
                description = stringResource(R.string.last_14_days),
                value = stats.forwardCount,
                icon = IconContent.ImageVectorContent(Icons.AutoMirrored.Filled.Send),
                tintColor = SlColor.Green
            )

            StatsCell(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = stringResource(R.string.blocked),
                description = stringResource(R.string.last_14_days),
                value = stats.blockCount,
                icon = IconContent.ImageVectorContent(Icons.Default.Block),
                tintColor = SlColor.Red
            )
        }
    }
}

@Composable
private fun StatsCell(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
    value: Int,
    icon: IconContent,
    tintColor: Color
) {
    Box(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(Spacing.medium)
            )
            .padding(Spacing.medium)
            .clip(RoundedCornerShape(Spacing.medium))
    ) {
        val iconModifier = Modifier
            .scale(2f)
            .alpha(0.2f)
            .align(Alignment.CenterEnd)
            .padding(end = Spacing.medium)

        when (icon) {
            is IconContent.ImageVectorContent -> Icon(
                modifier = iconModifier,
                imageVector = icon.vector,
                contentDescription = icon.contentDescription,
                tint = tintColor
            )

            is IconContent.PainterContent -> Icon(
                modifier = iconModifier,
                painter = icon.painter,
                contentDescription = icon.contentDescription,
                tint = tintColor
            )
        }

        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = title,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodySmall,
                    color = tintColor
                )

                Text(
                    modifier = Modifier.weight(1f),
                    text = description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End
                )
            }

            Text(
                text = "$value",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

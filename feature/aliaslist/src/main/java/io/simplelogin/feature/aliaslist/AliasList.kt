package io.simplelogin.feature.aliaslist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import io.simplelogin.core.data.PagingApiException
import io.simplelogin.core.designsystem.RetryButton
import io.simplelogin.core.designsystem.theme.SlColor
import io.simplelogin.core.designsystem.theme.Spacing
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.Stats
import io.simplelogin.core.model.preferences.AliasCellSelection
import io.simplelogin.core.model.preferences.AliasDisplayInfo
import io.simplelogin.core.model.preferences.AliasOptionsDisplay
import io.simplelogin.core.model.preferences.SwipeAction
import io.simplelogin.core.model.ui.AliasAction
import java.io.IOException

@Suppress("CyclomaticComplexMethod", "ComplexCondition")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AliasList(
    modifier: Modifier = Modifier,
    stats: Stats?,
    aliases: LazyPagingItems<Alias>,
    noAliasesMessage: String?,
    optionsDisplay: AliasOptionsDisplay,
    displayInfos: List<AliasDisplayInfo>,
    aliasCellSelection: AliasCellSelection,
    swipeFromStartToEndAction: SwipeAction,
    swipeFromEndToStartAction: SwipeAction,
    onRetry: () -> Unit,
    onAction: (AliasAction) -> Unit,
    onRefresh: () -> Unit
) {
    val listState = rememberLazyListState()
    val refreshState = aliases.loadState.refresh
    val appendState = aliases.loadState.append
    val currentError = when {
        refreshState is LoadState.Error -> refreshState.error.toApiError()
        appendState is LoadState.Error -> appendState.error.toApiError()
        else -> null
    }
    val refreshing = refreshState is LoadState.Loading
    val fetching = appendState is LoadState.Loading

    PullToRefreshBox(
        modifier = modifier,
        isRefreshing = refreshing,
        onRefresh = onRefresh
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = Spacing.regular,
                end = Spacing.regular,
                bottom = 80.dp // Avoid FAB
            ),
            state = listState
        ) {
            stats?.let {
                item {
                    StatsGrid(stats = it)
                }
            }

            item {
                Spacer(modifier = Modifier.height(Spacing.regular))
            }

            noAliasesMessage?.let {
                item {
                    if (aliases.itemCount == 0 && !refreshing && currentError == null) {
                        Text(text = it)
                    }
                }
            }

            items(count = aliases.itemCount, key = { index ->
                aliases.peek(index)?.id?.value ?: index
            }) { index ->
                val alias = aliases[index] ?: return@items
                AliasRow(
                    modifier = Modifier
                        .clip(
                            RoundedCornerShape(
                                topStart = if (index == 0) Spacing.regular else 0.dp,
                                topEnd = if (index == 0) Spacing.regular else 0.dp,
                                bottomStart = if (index == aliases.itemCount - 1) Spacing.regular else 0.dp,
                                bottomEnd = if (index == aliases.itemCount - 1) Spacing.regular else 0.dp,
                            )
                        )
                        .background(SlColor.ContentContainerBackgroundColor),
                    alias = alias,
                    cellSelection = aliasCellSelection,
                    optionsDisplay = optionsDisplay,
                    displayInfos = displayInfos,
                    swipeFromStartToEndAction = swipeFromStartToEndAction,
                    swipeFromEndToStartAction = swipeFromEndToStartAction,
                    onAction = onAction
                )

                if (index < aliases.itemCount - 1) {
                    HorizontalDivider()
                }
            }
            item {
                AnimatedVisibility(
                    visible = fetching,
                    enter = EnterTransition.None,
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentSize(Alignment.Center)
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (currentError != null) {
                item {
                    RetryButton(error = currentError, onRetry = onRetry)
                }
            }
        }
    }
}

private fun Throwable.toApiError(): ApiError = when (this) {
    is PagingApiException -> apiError
    is IOException -> ApiError.NoConnection
    is Exception -> ApiError.UnknownError(this)
    else -> ApiError.UnknownError(IllegalStateException(this))
}

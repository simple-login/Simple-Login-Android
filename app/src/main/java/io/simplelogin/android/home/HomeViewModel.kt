package io.simplelogin.android.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.simplelogin.android.R
import io.simplelogin.core.common.di.LoadingState
import io.simplelogin.core.common.di.LoadingStateFlow
import io.simplelogin.core.common.usecase.CopyToClipboardUseCase
import io.simplelogin.core.common.usecase.ObserveDeviceSettingsUseCase
import io.simplelogin.core.common.usecase.ObserveSessionSettingsUseCase
import io.simplelogin.core.common.usecase.ShowSnackbarFailureUseCase
import io.simplelogin.core.common.usecase.ShowSnackbarInformationUseCase
import io.simplelogin.core.data.AliasRepository
import io.simplelogin.core.data.StatsRepository
import io.simplelogin.core.data.SyncCoordinator
import io.simplelogin.core.designsystem.description
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.RandomMode
import io.simplelogin.core.model.ui.AliasFilterMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = HomeViewModel.Factory::class)
class HomeViewModel @AssistedInject constructor(
    @ApplicationContext private val context: Context,
    @LoadingState private val loadingState: LoadingStateFlow,
    @Assisted val apiKeyValue: String,
    private val aliasRepository: AliasRepository,
    private val statsRepository: StatsRepository,
    private val syncCoordinator: SyncCoordinator,
    private val copyToClipboard: CopyToClipboardUseCase,
    private val showSnackbarInformation: ShowSnackbarInformationUseCase,
    private val showSnackbarFailure: ShowSnackbarFailureUseCase,
    private val observeSessionSettings: ObserveSessionSettingsUseCase,
    private val observeDeviceSettings: ObserveDeviceSettingsUseCase
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(apiKeyValue: String): HomeViewModel
    }

    private val apiKey = ApiKey(apiKeyValue)
    private val aliasFilterModeFlow = MutableStateFlow(AliasFilterMode.ALL)
    private val searchQueryFlow = MutableStateFlow("")
    private val refreshGeneration = MutableStateFlow(0)

    val aliasPagingFlow = combine(aliasFilterModeFlow, refreshGeneration) { filter, _ -> filter }
        .flatMapLatest { filter -> aliasRepository.aliases(apiKeyValue, filter) }
        .cachedIn(viewModelScope)

    val searchPagingFlow = combine(
        searchQueryFlow.debounce(300).distinctUntilChanged(),
        refreshGeneration
    ) { query, _ -> query }
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(PagingData.empty())
            } else {
                aliasRepository.search(apiKeyValue, query)
            }
        }
        .cachedIn(viewModelScope)

    init {
        viewModelScope.launch {
            syncCoordinator.refreshTriggers().collect {
                refreshGeneration.update { it + 1 }
            }
        }
    }

    val stateFlow = combine(
        observeSessionSettings(),
        observeDeviceSettings(),
        aliasFilterModeFlow,
        statsRepository.observe()
    ) { session, deviceSettings, aliasFilterMode, stats ->
        HomeScreenState(
            userInfo = session.userInfo,
            deviceSettings = deviceSettings,
            aliasFilterMode = aliasFilterMode,
            stats = stats
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeScreenState.Default
    )

    fun copyAliasAddress(email: String) {
        viewModelScope.launch {
            copyToClipboard(
                label = context.getString(R.string.alias_address_label),
                content = email
            )
            showSnackbarInformation(context.getString(R.string.alias_address_copied, email))
        }
    }

    fun updateAliasFilterMode(newMode: AliasFilterMode) {
        aliasFilterModeFlow.value = newMode
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    @Suppress("UNUSED_PARAMETER")
    fun refresh(isSearching: Boolean) {
        refreshGeneration.update { it + 1 }
    }

    @Suppress("UNUSED_PARAMETER")
    fun toggle(alias: Alias, isSearching: Boolean) = mutate(
        action = { aliasRepository.toggle(apiKey, alias.id) },
        onSuccess = {
            val enabled = !alias.enabled
            val message = if (enabled) {
                context.getString(R.string.alias_is_enabled, alias.email)
            } else {
                context.getString(R.string.alias_is_disabled, alias.email)
            }
            showSnackbarInformation(message)
        }
    )

    @Suppress("UNUSED_PARAMETER")
    fun pin(alias: Alias, isSearching: Boolean) = mutate(
        action = { aliasRepository.pin(apiKey, alias.id) },
        onSuccess = {
            showSnackbarInformation(context.getString(R.string.alias_is_pinned, alias.email))
        }
    )

    @Suppress("UNUSED_PARAMETER")
    fun unpin(alias: Alias, isSearching: Boolean) = mutate(
        action = { aliasRepository.unpin(apiKey, alias.id) },
        onSuccess = {
            showSnackbarInformation(context.getString(R.string.alias_is_unpinned, alias.email))
        }
    )

    @Suppress("UNUSED_PARAMETER")
    fun delete(alias: Alias, isSearching: Boolean) = mutate(
        action = { aliasRepository.delete(apiKey, alias.id) },
        onSuccess = {
            showSnackbarInformation(context.getString(R.string.alias_is_deleted, alias.email))
        }
    )

    fun randomAlias(mode: RandomMode, note: String?) {
        viewModelScope.launch {
            aliasRepository.randomAlias(apiKey, mode, note).fold(
                onSuccess = { copyAndShowSnackbar(it) },
                onFailure = ::handle
            )
        }
    }

    fun handleCreatedAlias(alias: Alias) {
        viewModelScope.launch {
            aliasRepository.saveCreatedAlias(alias)
            copyAndShowSnackbar(alias)
        }
    }

    private fun mutate(
        action: suspend () -> Result<Unit, ApiError>,
        onSuccess: suspend () -> Unit
    ) {
        viewModelScope.launch {
            loadingState.value = true
            try {
                action().fold(
                    onSuccess = { onSuccess() },
                    onFailure = ::handle
                )
            } finally {
                loadingState.value = false
            }
        }
    }

    private suspend fun copyAndShowSnackbar(alias: Alias) {
        val settings = observeDeviceSettings().first()
        val copyAfterCreating = settings.copyAfterCreating
        if (copyAfterCreating) {
            copyToClipboard(
                label = context.getString(R.string.alias_address_label),
                content = alias.email
            )
        }
        val message = context.getString(
            if (copyAfterCreating) {
                R.string.alias_created_and_copied_to_clipboard
            } else {
                R.string.alias_created
            },
            alias.email
        )
        showSnackbarInformation(message)
    }

    private suspend fun handle(error: ApiError) {
        showSnackbarFailure(error.description(context))
    }
}

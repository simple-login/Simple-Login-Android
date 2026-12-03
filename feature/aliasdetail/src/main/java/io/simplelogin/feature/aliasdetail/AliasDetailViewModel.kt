package io.simplelogin.feature.aliasdetail

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.simplelogin.core.common.ActivityUiActionHandler
import io.simplelogin.core.common.PAGE_SIZE
import io.simplelogin.core.common.di.LoadingState
import io.simplelogin.core.common.di.LoadingStateFlow
import io.simplelogin.core.common.usecase.ObserveDeviceSettingsUseCase
import io.simplelogin.core.common.usecase.ObserveSessionSettingsUseCase
import io.simplelogin.core.common.usecase.ShowSnackbarFailureUseCase
import io.simplelogin.core.common.usecase.ShowSnackbarInformationUseCase
import io.simplelogin.core.data.AliasRepository
import io.simplelogin.core.designsystem.description
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.AliasActivity
import io.simplelogin.core.model.api.AliasId
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.Mailbox
import io.simplelogin.core.model.preferences.DevicePreferences
import io.simplelogin.core.model.ui.ActivityUiAction
import io.simplelogin.core.network.datasource.AliasDetailsRemoteDatasource
import io.simplelogin.core.network.datasource.MailboxesRemoteDatasource
import io.simplelogin.core.network.datasource.updateMailboxes
import io.simplelogin.core.network.datasource.updateName
import io.simplelogin.core.network.datasource.updateNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = AliasDetailViewModel.Factory::class)
class AliasDetailViewModel @AssistedInject constructor(
    @ApplicationContext private val context: Context,
    @Assisted private val aliasIdValue: Int,
    @Assisted val apiKeyValue: String,
    @LoadingState private val loadingState: LoadingStateFlow,
    private val showSnackbarInformation: ShowSnackbarInformationUseCase,
    private val showSnackbarFailure: ShowSnackbarFailureUseCase,
    private val observeSessionSettings: ObserveSessionSettingsUseCase,
    private val aliasRepository: AliasRepository,
    private val aliasDetailsRemoteDatasource: AliasDetailsRemoteDatasource,
    private val mailboxesRemoteDatasource: MailboxesRemoteDatasource,
    private val activityUiActionHandler: ActivityUiActionHandler,
    observeDeviceSettings: ObserveDeviceSettingsUseCase
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(aliasIdValue: Int, apiKeyValue: String): AliasDetailViewModel
    }

    private val aliasId = AliasId(aliasIdValue)

    private val _stateFlow =
        MutableStateFlow<AliasDetailScreenState>(AliasDetailScreenState.Loading)
    val stateFlow: StateFlow<AliasDetailScreenState> = _stateFlow

    private val _mailboxesToUpdateStateFlow = MutableStateFlow<List<Mailbox>?>(null)
    val mailboxesToUpdateStateFlow: StateFlow<List<Mailbox>?> = _mailboxesToUpdateStateFlow

    val devicePreferencesStateFlow = observeDeviceSettings().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DevicePreferences.Default
    )

    fun refresh() {
        withApiKey { apiKey ->
            val previous = _stateFlow.value as? AliasDetailScreenState.Loaded
            val cachedAlias = aliasRepository.observeAlias(aliasId).first()
            val displayedAlias = cachedAlias ?: previous?.alias
            _stateFlow.value = if (displayedAlias == null) {
                AliasDetailScreenState.Loading
            } else {
                AliasDetailScreenState.Loaded(
                    alias = displayedAlias,
                    activities = previous?.activities.orEmpty(),
                    hasMoreActivities = previous?.hasMoreActivities ?: false
                )
            }
            val alias =
                async(Dispatchers.IO) {
                    aliasDetailsRemoteDatasource.getAlias(apiKey = apiKey, aliasId = aliasId)
                }
            val activities =
                async(Dispatchers.IO) {
                    aliasDetailsRemoteDatasource.getActivities(
                        apiKey = apiKey,
                        aliasId = aliasId,
                        page = 0
                    )
                }
            handleResults(aliasResult = alias.await(), activitiesResult = activities.await())
        }
    }

    private fun handleResults(
        aliasResult: Result<Alias, ApiError>,
        activitiesResult: Result<List<AliasActivity>, ApiError>
    ) {
        when {
            aliasResult is Result.Success && activitiesResult is Result.Success ->
                _stateFlow.value = AliasDetailScreenState.Loaded(
                    alias = aliasResult.value,
                    activities = activitiesResult.value,
                    hasMoreActivities = activitiesResult.value.count() >= PAGE_SIZE
                )

            aliasResult is Result.Failure -> {
                if (_stateFlow.value !is AliasDetailScreenState.Loaded) {
                    _stateFlow.value = AliasDetailScreenState.Error(aliasResult.error)
                }
            }

            activitiesResult is Result.Failure -> {
                val current = _stateFlow.value as? AliasDetailScreenState.Loaded
                if (current == null) {
                    _stateFlow.value = AliasDetailScreenState.Loaded(
                        alias = (aliasResult as Result.Success).value,
                        activities = emptyList(),
                        hasMoreActivities = false
                    )
                } else {
                    _stateFlow.value = current.copy(alias = (aliasResult as Result.Success).value)
                }
            }
        }
    }

    fun updateNote(note: String, onSuccess: (Alias) -> Unit) {
        withApiKey { apiKey ->
            loadingState.value = true
            aliasDetailsRemoteDatasource.updateNote(
                apiKey = apiKey,
                aliasId = aliasId,
                note = note
            ).fold(onSuccess = {
                loadingState.value = false
                updateStateAlias {
                    val updated = it.copy(note = note)
                    onSuccess(updated)
                    updated
                }
                showSnackbarInformation(context.getString(R.string.note_updated))
            }, onFailure = ::handle)
        }
    }

    fun updateName(name: String, onSuccess: (Alias) -> Unit) {
        withApiKey { apiKey ->
            loadingState.value = true
            aliasDetailsRemoteDatasource.updateName(
                apiKey = apiKey,
                aliasId = aliasId,
                name = name
            ).fold(onSuccess = {
                loadingState.value = false
                updateStateAlias {
                    val updated = it.copy(name = name)
                    onSuccess(updated)
                    updated
                }
                showSnackbarInformation(context.getString(R.string.display_name_updated))
            }, onFailure = ::handle)
        }
    }

    fun getMailboxesToUpdate() {
        withApiKey { apiKey ->
            loadingState.value = true
            mailboxesRemoteDatasource.getMailboxes(apiKey)
                .fold(onSuccess = { mailboxes ->
                    loadingState.value = false
                    _mailboxesToUpdateStateFlow.value = mailboxes.value
                }, onFailure = ::handle)
        }
    }

    fun updateMailboxes(mailboxes: List<Mailbox>, onSuccess: (Alias) -> Unit) {
        withApiKey { apiKey ->
            loadingState.value = true
            aliasDetailsRemoteDatasource.updateMailboxes(
                apiKey = apiKey,
                aliasId = aliasId,
                mailboxes = mailboxes
            ).fold(onSuccess = {
                loadingState.value = false
                val mailboxLites = mailboxes.map { it.toMailboxLite() }
                updateStateAlias {
                    val updated = it.copy(mailboxes = mailboxLites)
                    onSuccess(updated)
                    updated
                }
                showSnackbarInformation(context.getString(R.string.mailboxes_updated))
            }, onFailure = ::handle)
        }
    }

    fun removeMailboxesToUpdate() {
        _mailboxesToUpdateStateFlow.value = null
    }

    fun handleActivityAction(activity: AliasActivity, action: ActivityUiAction) {
        viewModelScope.launch {
            activityUiActionHandler.handleActivityAction(activity = activity, action = action)
        }
    }

    private fun withApiKey(
        scope: CoroutineScope = viewModelScope,
        block: suspend CoroutineScope.(ApiKey) -> Unit
    ) {
        scope.launch {
            observeSessionSettings().collect { settings ->
                settings.apiKey?.let {
                    block(it)
                }
            }
        }
    }

    private fun updateStateAlias(block: (Alias) -> Alias) {
        val value = _stateFlow.value
        if (value is AliasDetailScreenState.Loaded) {
            val updatedAlias = block(value.alias)
            _stateFlow.value = value.copy(alias = updatedAlias)
        }
    }

    private suspend fun handle(error: ApiError) {
        loadingState.value = false
        showSnackbarFailure(error.description(context))
    }
}

package com.tdm.android.miner

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.tdm.android.data.AuthStorage
import com.tdm.android.data.CampaignFilter
import com.tdm.android.data.DropCampaignUi
import com.tdm.android.data.LiveStreamCandidate
import com.tdm.android.data.MinerPreferences
import com.tdm.android.data.MinerUiState
import com.tdm.android.data.PriorityMode
import com.tdm.android.data.TwitchSession
import com.tdm.android.network.ClaimDropStatus
import com.tdm.android.network.GqlRegistry
import com.tdm.android.network.InvalidTwitchTokenException
import com.tdm.android.network.TwitchAuthApi
import com.tdm.android.network.TwitchGqlClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MinerRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(MinerUiState())
    val state: StateFlow<MinerUiState> = _state.asStateFlow()

    private var minerJob: Job? = null
    private var prefs: MinerPreferences? = null
    private var networkCallbackRegistered = false
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val channelCooldowns = mutableMapOf<String, Long>()

    @Volatile
    private var switchSignal: CompletableDeferred<Unit>? = null

    @Volatile
    private var waitSignal: CompletableDeferred<Unit>? = null

    @Volatile
    private var preferredChannelLogin: String? = null

    @Volatile
    private var reapplyPrioritiesRequested: Boolean = false

    fun initPreferences(context: Context) {
        val appContext = context.applicationContext
        if (prefs == null) {
            prefs = MinerPreferences(appContext)
        }
        GqlRegistry.initCache(appContext)
        registerNetworkMonitor(appContext)

        val p = prefs ?: return
        _state.update {
            it.copy(
                priorityGames = p.getPriorityGames(),
                excludedGames = p.getExcludedGames(),
                priorityMode = p.getPriorityMode(),
                priorityOnly = p.isPriorityOnly(),
                skipUnconnected = p.isSkipUnconnected(),
                lastDropsFilter = p.getLastDropsFilter(),
                totalClaimedAllTime = p.getTotalClaimed(),
                lastGqlSyncMs = GqlRegistry.lastSyncMs,
                gqlSyncStatusText = GqlRegistry.syncStatusText
            )
        }
    }

    private fun registerNetworkMonitor(context: Context) {
        if (networkCallbackRegistered) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
            val initiallyOnline = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            _state.update { it.copy(isNetworkAvailable = initiallyOnline) }

            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = !_state.value.isNetworkAvailable
                    _state.update { it.copy(isNetworkAvailable = true) }
                    if (wasOffline) {
                        addLog("Интернет восстановлен.")
                        wakeUpNow()
                    }
                }

                override fun onLost(network: Network) {
                    val stillOnline = cm.getNetworkCapabilities(cm.activeNetwork)
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                    if (!stillOnline) {
                        val wasOnline = _state.value.isNetworkAvailable
                        _state.update { it.copy(isNetworkAvailable = false) }
                        if (wasOnline) {
                            addLog("Подключение к интернету потеряно.")
                        }
                    }
                }
            })
            networkCallbackRegistered = true
        }
    }

    fun addLog(message: String) {
        val line = "[${timeFormat.format(Date())}] $message"
        _state.update { cur ->
            val updated = (cur.logs + line).takeLast(150)
            cur.copy(logs = updated)
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    fun getLogsText(): String = _state.value.logs.joinToString("\n")

    fun wakeUpNow() {
        waitSignal?.complete(Unit)
    }

    fun reapplyPrioritiesNow() {
        if (!_state.value.isRunning) return
        reapplyPrioritiesRequested = true
        addLog("Переоцениваю приоритеты кампаний...")
        switchSignal?.complete(Unit)
        waitSignal?.complete(Unit)
    }

    fun switchToChannel(channelLogin: String) {
        if (!_state.value.isRunning) return
        preferredChannelLogin = channelLogin
        addLog("Переключаюсь на канал $channelLogin...")
        switchSignal?.complete(Unit)
        waitSignal?.complete(Unit)
    }

    fun refreshActiveChannels(context: Context, session: TwitchSession) {
        val camp = _state.value.activeCampaign ?: orderEligibleCampaigns(_state.value.campaigns).firstOrNull() ?: return
        scope.launch {
            try {
                val deviceId = AuthStorage(context).getOrCreateDeviceId()
                val gql = TwitchGqlClient(session, deviceId, ::addLog)
                val streams = gql.fetchLiveStreamsForCampaign(camp)
                _state.update { it.copy(channels = streams) }
                addLog("Список каналов обновлён (${camp.gameName}): ${streams.size} онлайн.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidTwitchTokenException) {
                handleAuthExpired(e.message)
            } catch (e: Exception) {
                addLog("Ошибка обновления каналов: ${e.message}")
            }
        }
    }

    fun addPriorityGame(gameName: String) {
        val trimmed = gameName.trim()
        if (trimmed.isEmpty()) return
        val p = prefs ?: return
        val excluded = _state.value.excludedGames.toMutableList()
        if (excluded.removeAll { it.equals(trimmed, ignoreCase = true) }) {
            p.saveExcludedGames(excluded)
        }
        val current = _state.value.priorityGames.toMutableList()
        if (current.none { it.equals(trimmed, ignoreCase = true) }) {
            current.add(trimmed)
            p.savePriorityGames(current)
        }
        _state.update { it.copy(priorityGames = current, excludedGames = excluded) }
    }

    fun addExcludedGame(gameName: String) {
        val trimmed = gameName.trim()
        if (trimmed.isEmpty()) return
        val p = prefs ?: return
        val priority = _state.value.priorityGames.toMutableList()
        if (priority.removeAll { it.equals(trimmed, ignoreCase = true) }) {
            p.savePriorityGames(priority)
        }
        val current = _state.value.excludedGames.toMutableList()
        if (current.none { it.equals(trimmed, ignoreCase = true) }) {
            current.add(trimmed)
            p.saveExcludedGames(current)
        }
        _state.update { it.copy(priorityGames = priority, excludedGames = current) }
    }

    fun togglePriorityGame(gameName: String) {
        val p = prefs ?: return
        val current = _state.value.priorityGames.toMutableList()
        if (current.any { it.equals(gameName, ignoreCase = true) }) {
            current.removeAll { it.equals(gameName, ignoreCase = true) }
            p.savePriorityGames(current)
            _state.update { it.copy(priorityGames = current) }
        } else {
            addPriorityGame(gameName)
        }
    }

    fun movePriorityGame(index: Int, delta: Int) {
        val p = prefs ?: return
        val current = _state.value.priorityGames.toMutableList()
        val target = index + delta
        if (index !in current.indices || target !in current.indices) return
        val item = current.removeAt(index)
        current.add(target, item)
        p.savePriorityGames(current)
        _state.update { it.copy(priorityGames = current) }
    }

    fun toggleExcludedGame(gameName: String) {
        val p = prefs ?: return
        val current = _state.value.excludedGames.toMutableList()
        if (current.any { it.equals(gameName, ignoreCase = true) }) {
            current.removeAll { it.equals(gameName, ignoreCase = true) }
            p.saveExcludedGames(current)
            _state.update { it.copy(excludedGames = current) }
        } else {
            addExcludedGame(gameName)
        }
    }

    fun setPriorityMode(mode: PriorityMode) {
        val p = prefs ?: return
        p.setPriorityMode(mode)
        _state.update { it.copy(priorityMode = mode) }
        addLog("Режим выбора: ${mode.title}")
    }

    fun setLastDropsFilter(filter: CampaignFilter) {
        val p = prefs ?: return
        p.setLastDropsFilter(filter)
        _state.update { it.copy(lastDropsFilter = filter) }
    }

    fun setPriorityOnly(enabled: Boolean) {
        val p = prefs ?: return
        p.setPriorityOnly(enabled)
        _state.update { it.copy(priorityOnly = enabled) }
    }

    fun setSkipUnconnected(enabled: Boolean) {
        val p = prefs ?: return
        p.setSkipUnconnected(enabled)
        _state.update { it.copy(skipUnconnected = enabled) }
    }

    fun forceSyncGqlHashes() {
        scope.launch {
            GqlRegistry.syncFromDevilXd(TwitchAuthApi.httpClient, force = true, log = ::addLog)
            _state.update {
                it.copy(
                    lastGqlSyncMs = GqlRegistry.lastSyncMs,
                    gqlSyncStatusText = GqlRegistry.syncStatusText
                )
            }
        }
    }

    fun manualClaimDrop(
        context: Context,
        session: TwitchSession,
        dropInstanceId: String,
        benefitName: String,
        gameName: String
    ) {
        initPreferences(context)
        scope.launch {
            try {
                val deviceId = AuthStorage(context).getOrCreateDeviceId()
                val gql = TwitchGqlClient(session, deviceId, ::addLog)
                when (gql.claimDropDetailed(dropInstanceId)) {
                    ClaimDropStatus.CLAIMED -> {
                        recordClaimedDrop(benefitName, gameName)
                        updateCampaignsInState(gql.fetchCampaigns())
                    }
                    ClaimDropStatus.ALREADY_CLAIMED -> {
                        addLog("Дроп «$benefitName» уже был получен ранее.")
                        updateCampaignsInState(gql.fetchCampaigns())
                    }
                    ClaimDropStatus.FAILED -> {
                        addLog("Twitch пока не подтвердил получение $benefitName.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidTwitchTokenException) {
                handleAuthExpired(e.message)
            } catch (e: Exception) {
                addLog("Ошибка при получении $benefitName: ${e.message}")
            }
        }
    }

    fun refreshCampaignsOnce(context: Context, session: TwitchSession) {
        initPreferences(context)
        scope.launch {
            _state.update { it.copy(isRefreshing = true) }
            try {
                val deviceId = AuthStorage(context).getOrCreateDeviceId()
                val gql = TwitchGqlClient(session, deviceId, ::addLog)
                GqlRegistry.syncFromDevilXd(TwitchAuthApi.httpClient, force = false, log = ::addLog)
                _state.update {
                    it.copy(
                        lastGqlSyncMs = GqlRegistry.lastSyncMs,
                        gqlSyncStatusText = GqlRegistry.syncStatusText
                    )
                }
                val campaigns = gql.fetchCampaigns()
                updateCampaignsInState(campaigns)
                addLog("Загружено кампаний: ${campaigns.size} (активных с дропами: ${campaigns.count { c -> c.isActive && c.hasUnclaimedDrops }}).")
                if (_state.value.isRunning) {
                    wakeUpNow()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidTwitchTokenException) {
                handleAuthExpired(e.message)
            } catch (e: Exception) {
                addLog("Ошибка загрузки кампаний: ${e.message}")
            } finally {
                _state.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun pauseMiningByUser() {
        _state.update { it.copy(isUserPaused = true) }
        stopMining()
    }

    fun markResumedByUser() {
        _state.update { it.copy(isUserPaused = false, isAuthExpired = false) }
    }

    fun resetSessionOnLogout() {
        stopMining()
        channelCooldowns.clear()
        reapplyPrioritiesRequested = false
        preferredChannelLogin = null
        _state.update {
            it.copy(
                isUserPaused = false,
                isAuthExpired = false,
                statusText = "Подготовка...",
                activeChannelLogin = null,
                activeChannelViewers = 0,
                activeGameName = null,
                activeCampaign = null,
                activeDrop = null,
                channels = emptyList(),
                campaigns = emptyList(),
                claimedSessionCount = 0,
                lastClaimedTitle = "",
                lastClaimedBody = "",
                lastCampaignsFetchMs = 0L,
                isRefreshing = false,
                logs = emptyList()
            )
        }
    }

    fun startMining(context: Context, session: TwitchSession) {
        initPreferences(context)
        if (minerJob?.isActive == true) return

        val deviceId = AuthStorage(context).getOrCreateDeviceId()
        _state.update {
            it.copy(
                isRunning = true,
                isUserPaused = false,
                isAuthExpired = false,
                statusText = "Запуск майнера..."
            )
        }

        minerJob = scope.launch {
            val gql = TwitchGqlClient(session, deviceId, ::addLog)
            var consecutiveErrors = 0
            var loggedOfflineWait = false

            try {
                addLog("Майнер запущен (${session.login}).")
                GqlRegistry.syncFromDevilXd(TwitchAuthApi.httpClient, force = false, log = ::addLog)
                _state.update {
                    it.copy(
                        lastGqlSyncMs = GqlRegistry.lastSyncMs,
                        gqlSyncStatusText = GqlRegistry.syncStatusText
                    )
                }

                var firstLoop = true
                while (isActive) {
                    try {
                        if (!_state.value.isNetworkAvailable) {
                            _state.update {
                                it.copy(
                                    statusText = "Нет подключения к интернету",
                                    activeChannelLogin = null,
                                    activeChannelViewers = 0
                                )
                            }
                            if (!loggedOfflineWait) {
                                addLog("Ожидаю восстановление интернета...")
                                loggedOfflineWait = true
                            }
                            waitWithWakeUp(60_000L)
                            continue
                        }
                        loggedOfflineWait = false

                        val nowClean = System.currentTimeMillis()
                        channelCooldowns.entries.removeAll { it.value <= nowClean }

                        if (reapplyPrioritiesRequested) {
                            reapplyPrioritiesRequested = false
                            preferredChannelLogin = null
                        } else {
                            val requestedLogin = preferredChannelLogin
                            if (!requestedLogin.isNullOrBlank()) {
                                preferredChannelLogin = null
                                val curCamp = _state.value.activeCampaign
                                val cachedStream = _state.value.channels.firstOrNull {
                                    it.channelLogin.equals(requestedLogin, ignoreCase = true)
                                }
                                if (curCamp != null && cachedStream != null && curCamp.isActive && curCamp.hasUnclaimedDrops) {
                                    consecutiveErrors = 0
                                    mineStreamSession(gql, curCamp, cachedStream, isConfirmedCampaign = false)
                                    continue
                                }
                            }
                        }

                        val cacheAgeMs = System.currentTimeMillis() - _state.value.lastCampaignsFetchMs
                        val campaigns = if (firstLoop && _state.value.campaigns.isNotEmpty() && cacheAgeMs < 120_000L) {
                            addLog("Использую свежий список кампаний.")
                            _state.value.campaigns
                        } else {
                            _state.update { it.copy(statusText = "Загрузка кампаний...") }
                            val loaded = gql.fetchCampaigns()
                            updateCampaignsInState(loaded)
                            _state.value.campaigns
                        }
                        firstLoop = false

                        val claimedAny = claimReadyDrops(gql, campaigns)
                        if (claimedAny) {
                            val updatedAfterClaim = try {
                                gql.fetchCampaigns()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: InvalidTwitchTokenException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            if (updatedAfterClaim != null) {
                                updateCampaignsInState(updatedAfterClaim)
                            }
                        }

                        val orderedCampaigns = orderEligibleCampaigns(_state.value.campaigns)
                        if (orderedCampaigns.isEmpty()) {
                            _state.update {
                                it.copy(
                                    statusText = "Нет подходящих активных кампаний",
                                    activeChannelLogin = null,
                                    activeChannelViewers = 0,
                                    activeGameName = null,
                                    activeCampaign = null,
                                    activeDrop = null,
                                    channels = emptyList()
                                )
                            }
                            consecutiveErrors = 0
                            addLog("Нет доступных активных кампаний. Следующая проверка через 5 мин.")
                            waitWithWakeUp(5 * 60_000L)
                            continue
                        }

                        val subOnlyCampaignIds = _state.value.campaigns
                            .filter { it.isSubOnly }
                            .map { it.id }
                            .toSet()

                        var selectedCampaign: DropCampaignUi? = null
                        var selectedStream: LiveStreamCandidate? = null
                        var selectedIsConfirmed = false
                        var foundStreams: List<LiveStreamCandidate> = emptyList()

                        var backupCampaign: DropCampaignUi? = null
                        var backupStream: LiveStreamCandidate? = null
                        var backupStreams: List<LiveStreamCandidate> = emptyList()
                        var backupLogMessage: String? = null

                        val now = System.currentTimeMillis()

                        for (camp in orderedCampaigns) {
                            val streams = try {
                                gql.fetchLiveStreamsForCampaign(camp)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: InvalidTwitchTokenException) {
                                throw e
                            } catch (e: Exception) {
                                addLog("Ошибка поиска каналов (${camp.gameName}): ${e.message}")
                                emptyList()
                            }

                            if (streams.isNotEmpty() && foundStreams.isEmpty()) {
                                foundStreams = streams
                            }

                            val eligibleStreams = streams.filter { (channelCooldowns[it.channelId] ?: 0L) <= now }
                            if (eligibleStreams.isEmpty()) continue

                            val candidateSlice = eligibleStreams.take(12)
                            val availMap = gql.fetchChannelsAvailableCampaignIdsBatch(
                                candidateSlice.map { it.channelId }
                            )

                            var confirmedStream: LiveStreamCandidate? = null
                            var subOrEmptyFallback: LiveStreamCandidate? = null
                            var subMaskedCount = 0
                            var otherCampaignFallback: LiveStreamCandidate? = null

                            for (s in candidateSlice) {
                                val activeIds = availMap[s.channelId]
                                if (activeIds != null && camp.id in activeIds) {
                                    confirmedStream = s
                                    break
                                }
                                if (activeIds == null || activeIds.isEmpty() || activeIds.all { it in subOnlyCampaignIds }) {
                                    if (activeIds != null && activeIds.isNotEmpty() && activeIds.all { it in subOnlyCampaignIds }) {
                                        subMaskedCount++
                                    }
                                    if (subOrEmptyFallback == null) {
                                        subOrEmptyFallback = s
                                    }
                                } else if (otherCampaignFallback == null) {
                                    otherCampaignFallback = s
                                }
                            }

                            if (confirmedStream != null) {
                                selectedCampaign = camp
                                selectedStream = confirmedStream
                                selectedIsConfirmed = true
                                foundStreams = streams
                                break
                            }

                            if (backupCampaign == null) {
                                if (subOrEmptyFallback != null) {
                                    backupCampaign = camp
                                    backupStream = subOrEmptyFallback
                                    backupStreams = streams
                                    backupLogMessage = if (subMaskedCount > 0) {
                                        "${subOrEmptyFallback.channelLogin}: API показал только подписочные дропы — проверяю обычные (${camp.gameName})."
                                    } else {
                                        "${subOrEmptyFallback.channelLogin}: статус кампании не подтверждён API — проверяю прогресс (${camp.gameName})."
                                    }
                                } else if (otherCampaignFallback != null) {
                                    backupCampaign = camp
                                    backupStream = otherCampaignFallback
                                    backupStreams = streams
                                    backupLogMessage =
                                        "${otherCampaignFallback.channelLogin}: API вернул другую кампанию — проверяю прогресс (${camp.gameName})."
                                }
                            }
                        }

                        if (selectedCampaign == null && backupCampaign != null && backupStream != null) {
                            selectedCampaign = backupCampaign
                            selectedStream = backupStream
                            selectedIsConfirmed = false
                            foundStreams = backupStreams
                            backupLogMessage?.let { addLog(it) }
                        }

                        _state.update { it.copy(channels = foundStreams) }

                        if (selectedCampaign == null || selectedStream == null) {
                            val firstCamp = orderedCampaigns.first()
                            _state.update {
                                it.copy(
                                    statusText = "Нет стримов с дропами",
                                    activeChannelLogin = null,
                                    activeChannelViewers = 0,
                                    activeGameName = firstCamp.gameName,
                                    activeCampaign = firstCamp,
                                    activeDrop = firstCamp.nextDrop
                                )
                            }
                            consecutiveErrors = 0
                            addLog("Сейчас нет живых стримов с активными дропами. Пауза 2 мин.")
                            waitWithWakeUp(2 * 60_000L)
                            continue
                        }

                        consecutiveErrors = 0
                        mineStreamSession(gql, selectedCampaign, selectedStream, selectedIsConfirmed)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: InvalidTwitchTokenException) {
                        handleAuthExpired(e.message)
                        return@launch
                    } catch (e: Exception) {
                        consecutiveErrors++
                        firstLoop = false
                        val retryDelaySec = (15 * consecutiveErrors).coerceAtMost(60)
                        val errMsg = e.message?.takeIf { it.isNotBlank() }
                            ?: e::class.simpleName
                            ?: "неизвестная ошибка"
                        addLog("Ошибка майнера: $errMsg. Автоперезапуск через ${retryDelaySec}с...")
                        _state.update {
                            it.copy(
                                statusText = "Ошибка сети, перезапуск через ${retryDelaySec}с...",
                                activeChannelLogin = null,
                                activeChannelViewers = 0
                            )
                        }
                        waitWithWakeUp(retryDelaySec * 1000L)
                    }
                }
            } catch (_: CancellationException) {
                addLog("Майнер остановлен.")
            } finally {
                switchSignal = null
                waitSignal = null
                _state.update { cur ->
                    cur.copy(
                        isRunning = false,
                        statusText = if (cur.isAuthExpired) "Сессия истекла — войдите снова" else "Остановлен",
                        activeChannelLogin = null,
                        activeChannelViewers = 0
                    )
                }
            }
        }
    }

    fun stopMining() {
        switchSignal?.complete(Unit)
        switchSignal = null
        waitSignal?.complete(Unit)
        waitSignal = null
        preferredChannelLogin = null
        reapplyPrioritiesRequested = false
        minerJob?.cancel()
        minerJob = null
        _state.update { cur ->
            cur.copy(
                isRunning = false,
                statusText = if (cur.isAuthExpired) "Сессия истекла — войдите снова" else "Остановлен",
                activeChannelLogin = null,
                activeChannelViewers = 0
            )
        }
    }

    private fun handleAuthExpired(detail: String?) {
        addLog("Ошибка авторизации Twitch: ${detail ?: "токен истёк или отозван"}. Требуется повторный вход.")
        _state.update {
            it.copy(
                isRunning = false,
                isAuthExpired = true,
                statusText = "Сессия истекла — войдите снова",
                activeChannelLogin = null,
                activeChannelViewers = 0
            )
        }
        minerJob?.cancel()
        minerJob = null
    }

    private suspend fun waitWithWakeUp(durationMs: Long) {
        val signal = CompletableDeferred<Unit>()
        waitSignal = signal
        withTimeoutOrNull(durationMs) { signal.await() }
        if (waitSignal === signal) waitSignal = null
    }

    private fun updateCampaignsInState(loaded: List<DropCampaignUi>) {
        _state.update { state ->
            val oldByCampId = state.campaigns.associateBy { it.id }
            val merged = loaded.map { newCamp ->
                val oldCamp = oldByCampId[newCamp.id]
                if (oldCamp == null) {
                    newCamp
                } else {
                    val oldDropsById = oldCamp.drops.associateBy { it.id }
                    val mergedDrops = newCamp.drops.map { newDrop ->
                        val oldDrop = oldDropsById[newDrop.id]
                        val activeMatch = if (state.activeDrop?.id == newDrop.id) state.activeDrop else null
                        val bestOldMin = maxOf(oldDrop?.currentMinutes ?: 0, activeMatch?.currentMinutes ?: 0)
                        val claimed = newDrop.isClaimed || (oldDrop?.isClaimed == true) || (activeMatch?.isClaimed == true)
                        newDrop.copy(
                            currentMinutes = if (claimed && newDrop.requiredMinutes > 0) {
                                maxOf(newDrop.requiredMinutes, bestOldMin, newDrop.currentMinutes)
                            } else {
                                maxOf(newDrop.currentMinutes, bestOldMin)
                            },
                            isClaimed = claimed,
                            dropInstanceId = newDrop.dropInstanceId ?: oldDrop?.dropInstanceId ?: activeMatch?.dropInstanceId
                        )
                    }
                    newCamp.copy(drops = mergedDrops)
                }
            }

            val updatedActiveCamp = state.activeCampaign?.let { cur ->
                merged.firstOrNull { it.id == cur.id } ?: cur
            }
            val updatedActiveDrop = state.activeDrop?.let { curDrop ->
                updatedActiveCamp?.drops?.firstOrNull { it.id == curDrop.id } ?: curDrop
            }

            state.copy(
                campaigns = merged,
                activeCampaign = updatedActiveCamp,
                activeDrop = updatedActiveDrop,
                lastCampaignsFetchMs = System.currentTimeMillis()
            )
        }
    }

    private fun syncDropProgressIntoState(
        campaignId: String,
        dropId: String,
        newMinutes: Int,
        newRequired: Int,
        isClaimed: Boolean,
        dropInstanceId: String?
    ) {
        _state.update { state ->
            var updatedActiveCamp = state.activeCampaign
            var updatedActiveDrop = state.activeDrop

            val updatedCampaigns = state.campaigns.map { camp ->
                if (camp.id != campaignId) camp
                else {
                    val newDrops = camp.drops.map { d ->
                        if (d.id != dropId) d
                        else d.copy(
                            currentMinutes = maxOf(d.currentMinutes, newMinutes),
                            requiredMinutes = if (newRequired > 0) newRequired else d.requiredMinutes,
                            isClaimed = d.isClaimed || isClaimed,
                            dropInstanceId = dropInstanceId ?: d.dropInstanceId
                        ).also { updated ->
                            if (updatedActiveDrop?.id == updated.id) {
                                updatedActiveDrop = updated
                            }
                        }
                    }
                    val updatedCamp = camp.copy(drops = newDrops)
                    if (updatedActiveCamp?.id == updatedCamp.id) {
                        updatedActiveCamp = updatedCamp
                    }
                    updatedCamp
                }
            }

            state.copy(
                campaigns = updatedCampaigns,
                activeCampaign = updatedActiveCamp,
                activeDrop = updatedActiveDrop
            )
        }
    }

    private fun recordClaimedDrop(benefitName: String, gameName: String) {
        val total = prefs?.incrementTotalClaimed() ?: (_state.value.totalClaimedAllTime + 1)
        _state.update {
            it.copy(
                claimedSessionCount = it.claimedSessionCount + 1,
                totalClaimedAllTime = total,
                lastClaimedSeq = it.lastClaimedSeq + 1,
                lastClaimedTitle = "Дроп получен: $gameName",
                lastClaimedBody = benefitName
            )
        }
        addLog("ЗАБРАН ДРОП: $benefitName ($gameName)")
    }

    private suspend fun claimReadyDrops(gql: TwitchGqlClient, campaigns: List<DropCampaignUi>): Boolean {
        var claimedAny = false
        for (camp in campaigns) {
            for (drop in camp.drops) {
                val instanceId = drop.dropInstanceId
                if (drop.canClaim && !instanceId.isNullOrBlank()) {
                    try {
                        when (gql.claimDropDetailed(instanceId)) {
                            ClaimDropStatus.CLAIMED -> {
                                syncDropProgressIntoState(
                                    camp.id,
                                    drop.id,
                                    drop.requiredMinutes,
                                    drop.requiredMinutes,
                                    isClaimed = true,
                                    dropInstanceId = instanceId
                                )
                                recordClaimedDrop(drop.benefitName, camp.gameName)
                                claimedAny = true
                            }
                            ClaimDropStatus.ALREADY_CLAIMED -> {
                                syncDropProgressIntoState(
                                    camp.id,
                                    drop.id,
                                    drop.requiredMinutes,
                                    drop.requiredMinutes,
                                    isClaimed = true,
                                    dropInstanceId = instanceId
                                )
                                addLog("Дроп «${drop.benefitName}» уже был забран ранее.")
                                claimedAny = true
                            }
                            ClaimDropStatus.FAILED -> Unit
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: InvalidTwitchTokenException) {
                        throw e
                    } catch (e: Exception) {
                        addLog("Не удалось забрать ${drop.benefitName}: ${e.message}")
                    }
                }
            }
        }
        return claimedAny
    }

    private fun orderEligibleCampaigns(campaigns: List<DropCampaignUi>): List<DropCampaignUi> {
        val excluded = _state.value.excludedGames
        val skipUnconnected = _state.value.skipUnconnected
        val priorities = _state.value.priorityGames
        val mode = _state.value.priorityMode

        val eligible = campaigns.filter { c ->
            c.isActive &&
                c.hasUnclaimedDrops &&
                c.nextDrop != null &&
                excluded.none { ex -> ex.equals(c.gameName, ignoreCase = true) } &&
                (!skipUnconnected || c.isAccountConnected)
        }
        if (eligible.isEmpty()) return emptyList()

        val inPriority = eligible.filter { c ->
            priorities.any { p -> p.equals(c.gameName, ignoreCase = true) }
        }
        val others = if (_state.value.priorityOnly) {
            emptyList()
        } else {
            eligible.filter { c -> c !in inPriority }
        }

        val sortedPriority = when (mode) {
            PriorityMode.LIST_ORDER -> {
                inPriority.sortedWith(
                    compareBy<DropCampaignUi> { c ->
                        priorities.indexOfFirst { p -> p.equals(c.gameName, ignoreCase = true) }
                    }
                        .thenByDescending { it.isAccountConnected }
                        .thenBy { it.endsAtEpochMs }
                )
            }
            PriorityMode.ENDING_SOONEST -> {
                inPriority.sortedWith(
                    compareBy<DropCampaignUi> { it.endsAtEpochMs }
                        .thenByDescending { it.isAccountConnected }
                )
            }
            PriorityMode.LOWEST_AVAILABILITY -> {
                inPriority.sortedWith(
                    compareBy<DropCampaignUi> { it.rarityScore }
                        .thenBy { it.endsAtEpochMs }
                        .thenByDescending { it.isAccountConnected }
                )
            }
        }

        val sortedOthers = when (mode) {
            PriorityMode.LIST_ORDER -> {
                others.sortedWith(
                    compareByDescending<DropCampaignUi> { it.isAccountConnected }
                        .thenBy { it.endsAtEpochMs }
                )
            }
            PriorityMode.ENDING_SOONEST -> {
                others.sortedWith(
                    compareBy<DropCampaignUi> { it.endsAtEpochMs }
                        .thenByDescending { it.isAccountConnected }
                )
            }
            PriorityMode.LOWEST_AVAILABILITY -> {
                others.sortedWith(
                    compareBy<DropCampaignUi> { it.rarityScore }
                        .thenBy { it.endsAtEpochMs }
                        .thenByDescending { it.isAccountConnected }
                )
            }
        }

        return sortedPriority + sortedOthers
    }

    private suspend fun mineStreamSession(
        gql: TwitchGqlClient,
        campaign: DropCampaignUi,
        stream: LiveStreamCandidate,
        isConfirmedCampaign: Boolean = true
    ) {
        var currentCampaign = campaign
        addLog("Смотрим ${stream.channelLogin} (${currentCampaign.gameName}, зрителей: ${stream.viewers})")
        var playlistUrl = gql.getLowestStreamPlaylistUrl(stream.channelLogin) ?: run {
            addLog("Не удалось получить поток ${stream.channelLogin}, ищу другой канал...")
            channelCooldowns[stream.channelId] = System.currentTimeMillis() + 5 * 60_000L
            delay(5_000)
            return
        }

        var currentDrop = currentCampaign.nextDrop
        _state.update {
            it.copy(
                statusText = "Майнинг: ${stream.channelLogin}",
                activeChannelLogin = stream.channelLogin,
                activeChannelViewers = stream.viewers,
                activeGameName = currentCampaign.gameName,
                activeCampaign = currentCampaign,
                activeDrop = currentDrop
            )
        }

        val seenChunks = mutableSetOf<String>()
        var tick = 0
        var loggedChunksOnce = false
        var lastMinutes = currentDrop?.currentMinutes ?: 0
        var hasAnyProgressInSession = false
        var lastProgressChangeMs = System.currentTimeMillis()
        val sessionStartMs = System.currentTimeMillis()

        while (System.currentTimeMillis() - sessionStartMs < 20 * 60_000L) {
            if (!preferredChannelLogin.isNullOrBlank() || reapplyPrioritiesRequested) return
            if (!_state.value.isNetworkAvailable) return

            val chunksSent = gql.sendWatchHeartbeat(playlistUrl, seenChunks)
            if (chunksSent <= 0) {
                addLog("Поток ${stream.channelLogin} прервался, переподключение...")
                var refreshed = gql.getLowestStreamPlaylistUrl(stream.channelLogin)
                if (refreshed.isNullOrBlank()) {
                    delay(3_000)
                    refreshed = gql.getLowestStreamPlaylistUrl(stream.channelLogin)
                }
                if (refreshed.isNullOrBlank()) {
                    addLog("Канал ${stream.channelLogin} недоступен или оффлайн. Смена канала.")
                    return
                }
                playlistUrl = refreshed
                seenChunks.clear()
                loggedChunksOnce = false
            } else if (!loggedChunksOnce) {
                addLog("Просмотр подтверждён (HEAD x$chunksSent чанков).")
                loggedChunksOnce = true
            }

            tick++
            var checkedInventoryThisTick = false
            val activeDropSnap = currentDrop

            if (tick % 3 == 0 && activeDropSnap != null) {
                val progress = gql.fetchCurrentDrop(stream.channelId)
                if (progress != null) {
                    val matchedInCampaign = currentCampaign.drops.firstOrNull {
                        it.id == progress.dropId && it.isTimeBased
                    }
                    if (progress.dropId == activeDropSnap.id) {
                        val updatedMinutes = maxOf(activeDropSnap.currentMinutes, progress.currentMinutes)
                        if (updatedMinutes > lastMinutes) {
                            lastMinutes = updatedMinutes
                            hasAnyProgressInSession = true
                            lastProgressChangeMs = System.currentTimeMillis()
                            addLog("Прогресс «${activeDropSnap.benefitName}»: $updatedMinutes/${activeDropSnap.requiredMinutes} мин")
                        }
                        val nextReq = if (progress.requiredMinutes > 0) progress.requiredMinutes else activeDropSnap.requiredMinutes
                        val nextDropState = activeDropSnap.copy(
                            currentMinutes = updatedMinutes,
                            requiredMinutes = nextReq
                        )
                        currentDrop = nextDropState
                        _state.update { it.copy(activeDrop = nextDropState) }
                        syncDropProgressIntoState(currentCampaign.id, activeDropSnap.id, updatedMinutes, nextReq, false, null)

                        if (nextDropState.requiredMinutes > 0 && nextDropState.currentMinutes >= nextDropState.requiredMinutes) {
                            addLog("Дроп готов к получению! Забираю...")
                            return
                        }
                    } else if (matchedInCampaign != null && !matchedInCampaign.isClaimed) {
                        val updatedMinutes = maxOf(matchedInCampaign.currentMinutes, progress.currentMinutes)
                        if (updatedMinutes > matchedInCampaign.currentMinutes) {
                            hasAnyProgressInSession = true
                        }
                        lastMinutes = updatedMinutes
                        lastProgressChangeMs = System.currentTimeMillis()
                        val switched = matchedInCampaign.copy(currentMinutes = updatedMinutes)
                        currentDrop = switched
                        _state.update { it.copy(activeDrop = switched) }
                        syncDropProgressIntoState(currentCampaign.id, switched.id, updatedMinutes, switched.requiredMinutes, false, null)
                        addLog("Отслеживается дроп «${switched.benefitName}»: ${switched.currentMinutes}/${switched.requiredMinutes} мин")
                    } else {
                        val otherMatch = _state.value.campaigns.firstNotNullOfOrNull { c ->
                            val d = c.drops.firstOrNull { it.id == progress.dropId && !it.isClaimed && it.isTimeBased }
                            if (d != null) c to d else null
                        }
                        if (otherMatch != null) {
                            val (otherCamp, otherDrop) = otherMatch
                            val updatedMinutes = maxOf(otherDrop.currentMinutes, progress.currentMinutes)
                            if (updatedMinutes > otherDrop.currentMinutes) {
                                hasAnyProgressInSession = true
                            }
                            lastMinutes = updatedMinutes
                            lastProgressChangeMs = System.currentTimeMillis()
                            val nextReq = if (progress.requiredMinutes > 0) progress.requiredMinutes else otherDrop.requiredMinutes
                            val switched = otherDrop.copy(
                                currentMinutes = updatedMinutes,
                                requiredMinutes = nextReq
                            )
                            currentCampaign = otherCamp
                            currentDrop = switched
                            _state.update {
                                it.copy(
                                    activeGameName = otherCamp.gameName,
                                    activeCampaign = otherCamp,
                                    activeDrop = switched
                                )
                            }
                            syncDropProgressIntoState(otherCamp.id, switched.id, updatedMinutes, nextReq, false, null)
                            addLog("Twitch засчитывает «${switched.benefitName}» (${otherCamp.gameName}): ${switched.currentMinutes}/${switched.requiredMinutes} мин")

                            if (switched.requiredMinutes > 0 && switched.currentMinutes >= switched.requiredMinutes) {
                                addLog("Дроп готов к получению! Забираю...")
                                return
                            }
                        }
                    }
                } else {
                    checkedInventoryThisTick = true
                    val invSnap = gql.fetchDropProgressFromInventory(currentCampaign.id, activeDropSnap.id)
                    if (invSnap != null) {
                        val updatedMinutes = maxOf(activeDropSnap.currentMinutes, invSnap.currentMinutes)
                        if (updatedMinutes > lastMinutes) {
                            lastMinutes = updatedMinutes
                            hasAnyProgressInSession = true
                            lastProgressChangeMs = System.currentTimeMillis()
                            addLog("Инвентарь «${activeDropSnap.benefitName}»: $updatedMinutes/${activeDropSnap.requiredMinutes} мин")
                        }
                        val nextDropState = activeDropSnap.copy(
                            currentMinutes = updatedMinutes,
                            isClaimed = invSnap.isClaimed,
                            dropInstanceId = invSnap.dropInstanceId ?: activeDropSnap.dropInstanceId
                        )
                        currentDrop = nextDropState
                        _state.update { it.copy(activeDrop = nextDropState) }
                        syncDropProgressIntoState(
                            currentCampaign.id,
                            activeDropSnap.id,
                            updatedMinutes,
                            activeDropSnap.requiredMinutes,
                            invSnap.isClaimed,
                            invSnap.dropInstanceId
                        )
                        if (invSnap.isClaimed || (nextDropState.requiredMinutes > 0 && nextDropState.currentMinutes >= nextDropState.requiredMinutes)) {
                            addLog("Дроп выполнен! Обновляю и забираю...")
                            return
                        }
                    }
                }
            }

            val dropForInv = currentDrop
            if (tick % 6 == 0 && !checkedInventoryThisTick && dropForInv != null) {
                val invSnap = gql.fetchDropProgressFromInventory(currentCampaign.id, dropForInv.id)
                if (invSnap != null) {
                    val updatedMinutes = maxOf(dropForInv.currentMinutes, invSnap.currentMinutes)
                    if (updatedMinutes > lastMinutes) {
                        lastMinutes = updatedMinutes
                        hasAnyProgressInSession = true
                        lastProgressChangeMs = System.currentTimeMillis()
                        addLog("Инвентарь «${dropForInv.benefitName}»: $updatedMinutes/${dropForInv.requiredMinutes} мин")
                    }
                    val nextDropState = dropForInv.copy(
                        currentMinutes = updatedMinutes,
                        isClaimed = invSnap.isClaimed,
                        dropInstanceId = invSnap.dropInstanceId ?: dropForInv.dropInstanceId
                    )
                    currentDrop = nextDropState
                    _state.update { it.copy(activeDrop = nextDropState) }
                    syncDropProgressIntoState(
                        currentCampaign.id,
                        dropForInv.id,
                        updatedMinutes,
                        dropForInv.requiredMinutes,
                        invSnap.isClaimed,
                        invSnap.dropInstanceId
                    )
                    if (invSnap.isClaimed || (nextDropState.requiredMinutes > 0 && nextDropState.currentMinutes >= nextDropState.requiredMinutes)) {
                        addLog("Дроп выполнен! Обновляю и забираю...")
                        return
                    }
                }
            }

            if (!isConfirmedCampaign && !hasAnyProgressInSession && tick >= 15 &&
                System.currentTimeMillis() - sessionStartMs >= 5 * 60_000L
            ) {
                addLog("Прогресс на ${stream.channelLogin} не начался за 5 мин — пробую другой канал.")
                channelCooldowns[stream.channelId] = System.currentTimeMillis() + 15 * 60_000L
                return
            }

            if (tick >= 18 && System.currentTimeMillis() - lastProgressChangeMs >= 6 * 60_000L) {
                addLog("Прогресс на ${stream.channelLogin} не растёт 6 мин — меняю стримера.")
                channelCooldowns[stream.channelId] = System.currentTimeMillis() + 15 * 60_000L
                return
            }

            val signal = CompletableDeferred<Unit>()
            switchSignal = signal
            withTimeoutOrNull(20_000) { signal.await() }
            if (switchSignal === signal) switchSignal = null
        }
    }
}

package com.tdm.android.network

import com.tdm.android.data.AllowedChannel
import com.tdm.android.data.DropBenefitUi
import com.tdm.android.data.DropCampaignUi
import com.tdm.android.data.LiveStreamCandidate
import com.tdm.android.data.TimedDropUi
import com.tdm.android.data.TwitchSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant

data class CurrentDropProgress(
    val dropId: String,
    val currentMinutes: Int,
    val requiredMinutes: Int
)

data class DropProgressSnapshot(
    val currentMinutes: Int,
    val isClaimed: Boolean,
    val dropInstanceId: String?
)

enum class ClaimDropStatus {
    CLAIMED,
    ALREADY_CLAIMED,
    FAILED
}

private data class ClaimedBenefitEntry(
    val benefitId: String,
    val lastAwardedAtMs: Long
)

class TwitchGqlClient(
    private val session: TwitchSession,
    private val deviceId: String,
    private val log: (String) -> Unit
) {
    private val client = TwitchAuthApi.httpClient
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun buildOperationJson(key: String, variables: JsonObject): JsonObject {
        val def = GqlRegistry.get(key)
            ?: throw IllegalStateException("Неизвестный GQL-запрос: $key")
        val mergedVars = buildJsonObject {
            def.defaultVariables.forEach { (k, v) -> put(k, v) }
            variables.forEach { (k, v) -> put(k, v) }
        }
        return buildJsonObject {
            put("operationName", def.operationName)
            put("variables", mergedVars)
            put("extensions", buildJsonObject {
                put("persistedQuery", buildJsonObject {
                    put("version", 1)
                    put("sha256Hash", def.sha256Hash)
                })
            })
        }
    }

    suspend fun gqlSingle(
        key: String,
        variables: JsonObject = buildJsonObject {},
        allowRetry: Boolean = true
    ): JsonObject = withContext(Dispatchers.IO) {
        val payload = buildOperationJson(key, variables).toString()
        val respObj = executeRawGql(payload).asObj()
            ?: throw IllegalStateException("Пустой GQL-ответ для $key")

        val errors = respObj["errors"].asArr()
        if (!errors.isNullOrEmpty()) {
            val messages = errors.mapNotNull { it.asObj()?.get("message").asStr() }
            if (allowRetry && messages.any { it.contains("PersistedQueryNotFound", ignoreCase = true) }) {
                log("GQL $key: PersistedQueryNotFound — обновляю хеши с GitHub DevilXD...")
                GqlRegistry.syncFromDevilXd(client, force = true, log = log)
                return@withContext gqlSingle(key, variables, allowRetry = false)
            }
            if (allowRetry && messages.any {
                    it.contains("service error", ignoreCase = true) ||
                        it.contains("timeout", ignoreCase = true) ||
                        it.contains("deadline", ignoreCase = true)
                }
            ) {
                delay(1500)
                return@withContext gqlSingle(key, variables, allowRetry = false)
            }
            if (respObj["data"].asObj() == null) {
                throw IllegalStateException("GQL ошибка ($key): ${messages.joinToString()}")
            }
        }
        respObj
    }

    suspend fun gqlBatchAligned(
        items: List<Pair<String, JsonObject>>,
        allowRetry: Boolean = true
    ): List<JsonObject?> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyList()
        val arrayPayload = buildJsonArray {
            items.forEach { (k, v) -> add(buildOperationJson(k, v)) }
        }.toString()

        val respArr = executeRawGql(arrayPayload).asArr()
            ?: return@withContext List(items.size) { null }

        val hasNotFound = respArr.any { elem ->
            elem.asObj()?.get("errors").asArr()?.any { err ->
                err.asObj()?.get("message").asStr()?.contains("PersistedQueryNotFound", ignoreCase = true) == true
            } == true
        }
        if (allowRetry && hasNotFound) {
            log("Batch GQL: PersistedQueryNotFound — обновляю хеши с GitHub DevilXD...")
            GqlRegistry.syncFromDevilXd(client, force = true, log = log)
            return@withContext gqlBatchAligned(items, allowRetry = false)
        }

        respArr.map { it.asObj() }
    }

    suspend fun gqlBatch(
        items: List<Pair<String, JsonObject>>,
        allowRetry: Boolean = true
    ): List<JsonObject> = gqlBatchAligned(items, allowRetry).filterNotNull()

    private suspend fun executeRawGql(jsonBody: String): JsonElement {
        val retryDelays = longArrayOf(1500L, 3000L)
        var lastException: Exception? = null

        for (attempt in 0..retryDelays.size) {
            val request = Request.Builder()
                .url("https://gql.twitch.tv/gql")
                .header("Client-Id", TwitchAuthApi.ANDROID_APP_CLIENT_ID)
                .header("Authorization", "OAuth ${session.accessToken}")
                .header("X-Device-Id", deviceId)
                .header("User-Agent", GqlRegistry.androidUserAgent)
                .header("Accept", "*/*")
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 401) {
                        throw InvalidTwitchTokenException("Сессия Twitch истекла или отозвана (HTTP 401)")
                    }
                    if (response.code in intArrayOf(429, 502, 503, 504) && attempt < retryDelays.size) {
                        lastException = IllegalStateException("HTTP ${response.code} от GQL")
                    } else if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code} от GQL: ${body.take(180)}")
                    } else {
                        return json.parseToJsonElement(body)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidTwitchTokenException) {
                throw e
            } catch (e: IOException) {
                lastException = e
                if (attempt >= retryDelays.size) throw e
            }

            if (attempt < retryDelays.size) {
                delay(retryDelays[attempt])
            }
        }
        throw lastException ?: IllegalStateException("Не удалось выполнить GQL-запрос")
    }

    suspend fun fetchCampaigns(): List<DropCampaignUi> {
        val invResp = gqlSingle("Inventory")
        val inventoryObj = invResp["data"].asObj()?.get("currentUser").asObj()?.get("inventory").asObj()

        val progressMap = mutableMapOf<String, MutableMap<String, DropProgressSnapshot>>()
        inventoryObj?.get("dropCampaignsInProgress").asArr()?.forEach { campEl ->
            val campObj = campEl.asObj() ?: return@forEach
            val campId = campObj["id"].asStr() ?: return@forEach
            val map = progressMap.getOrPut(campId) { mutableMapOf() }
            campObj["timeBasedDrops"].asArr()?.forEach { dropEl ->
                val dropObj = dropEl.asObj() ?: return@forEach
                val dropId = dropObj["id"].asStr() ?: return@forEach
                val selfObj = dropObj["self"].asObj()
                map[dropId] = DropProgressSnapshot(
                    currentMinutes = selfObj?.get("currentMinutesWatched").asInt() ?: 0,
                    isClaimed = selfObj?.get("isClaimed").asBool() ?: false,
                    dropInstanceId = selfObj?.get("dropInstanceID").asStr()
                )
            }
        }

        val claimedBenefits = mutableListOf<ClaimedBenefitEntry>()
        inventoryObj?.get("gameEventDrops").asArr()?.forEach { bEl ->
            val bObj = bEl.asObj() ?: return@forEach
            val bId = bObj["id"].asStr() ?: return@forEach
            val count = bObj["totalCount"].asInt() ?: 0
            val awardedMs = parseIsoTime(bObj["lastAwardedAt"].asStr())
            if (count > 0 && awardedMs > 0L) {
                claimedBenefits.add(ClaimedBenefitEntry(bId, awardedMs))
            }
        }

        var campResp: JsonObject? = null
        var rawCampaigns: JsonArray? = null
        val retryDelaysMs = listOf(2000L, 3000L, 4000L)

        for (attempt in 0..retryDelaysMs.size) {
            campResp = gqlSingle("Campaigns", allowRetry = attempt == 0)
            rawCampaigns = campResp["data"].asObj()
                ?.get("currentUser").asObj()
                ?.get("dropCampaigns").asArr()
            if (rawCampaigns != null) break
            if (attempt < retryDelaysMs.size) {
                delay(retryDelaysMs[attempt])
            }
        }

        if (rawCampaigns == null) {
            val messages = campResp?.get("errors").asArr()
                ?.mapNotNull { it.asObj()?.get("message").asStr() }
                .orEmpty()
            val detail = if (messages.isNotEmpty()) {
                messages.groupingBy { it }.eachCount().entries.joinToString { (m, c) ->
                    if (c > 1) "$m (x$c)" else m
                }
            } else {
                "пустой ответ dropCampaigns"
            }
            throw IllegalStateException("Twitch не вернул кампании: $detail")
        }

        val baseList = rawCampaigns.mapNotNull { it.asObj() }.filter { obj ->
            val st = obj["status"].asStr().orEmpty()
            st.equals("ACTIVE", ignoreCase = true) || st.equals("UPCOMING", ignoreCase = true)
        }

        val detailsById = mutableMapOf<String, JsonObject>()
        val chunks = baseList.mapNotNull { it["id"].asStr() }.chunked(15)
        for (chunkIds in chunks) {
            val batchReq = chunkIds.map { cid ->
                "CampaignDetails" to buildJsonObject {
                    put("channelLogin", session.userId)
                    put("dropID", cid)
                }
            }
            val batchResp = gqlBatch(batchReq)
            for (respObj in batchResp) {
                val cObj = respObj["data"].asObj()?.get("user").asObj()?.get("dropCampaign").asObj()
                    ?: continue
                val cid = cObj["id"].asStr()
                if (!cid.isNullOrBlank()) {
                    detailsById[cid] = cObj
                }
            }
        }

        val result = mutableListOf<DropCampaignUi>()
        for (base in baseList) {
            val id = base["id"].asStr() ?: continue
            val detail = detailsById[id]
            val detailGame = detail?.get("game").asObj()
            val baseGame = base["game"].asObj()
            val gameObj = detailGame ?: baseGame
            val selfObj = detail?.get("self").asObj() ?: base["self"].asObj()
            val allowObj = detail?.get("allow").asObj()

            val aclEnabled = allowObj?.get("isEnabled").asBool() ?: false
            val aclChannels = allowObj?.get("channels").asArr().orEmpty().mapNotNull { chEl ->
                val ch = chEl.asObj() ?: return@mapNotNull null
                val chId = ch["id"].asStr() ?: return@mapNotNull null
                val login = ch["name"].asStr() ?: return@mapNotNull null
                val disp = ch["displayName"].asStr() ?: login
                AllowedChannel(chId, login, disp)
            }

            val campProgress = progressMap[id].orEmpty()
            val dropsArr = detail?.get("timeBasedDrops").asArr().orEmpty()
            val drops = dropsArr.mapNotNull { dEl ->
                val dObj = dEl.asObj() ?: return@mapNotNull null
                val dropId = dObj["id"].asStr() ?: return@mapNotNull null
                val dropName = dObj["name"].asStr() ?: "Drop"
                val reqMin = dObj["requiredMinutesWatched"].asInt() ?: 0
                val reqSubs = dObj["requiredSubs"].asInt() ?: 0
                val prog = campProgress[dropId]

                val benefits = dObj["benefitEdges"].asArr().orEmpty().mapNotNull { edgeEl ->
                    val benefitObj = edgeEl.asObj()?.get("benefit").asObj() ?: return@mapNotNull null
                    val bId = benefitObj["id"].asStr().orEmpty()
                    val bName = benefitObj["name"].asStr() ?: dropName
                    val bImage = benefitObj["imageAssetURL"].asStr()
                    DropBenefitUi(
                        id = bId,
                        name = bName,
                        imageUrl = bImage
                    )
                }
                val firstBenefit = benefits.firstOrNull()
                val benefitId = firstBenefit?.id.orEmpty()
                val benefitName = firstBenefit?.name ?: dropName
                val benefitImage = firstBenefit?.imageUrl

                val dropStartMs = parseIsoTime(dObj["startAt"].asStr())
                val dropEndMs = parseIsoTime(dObj["endAt"].asStr())
                val matchedInInventory = dropStartMs > 0L &&
                    dropEndMs > 0L &&
                    benefits.any { b ->
                        b.id.isNotBlank() &&
                            claimedBenefits.any { it.benefitId == b.id && it.lastAwardedAtMs in dropStartMs..dropEndMs }
                    }

                val curMin = prog?.currentMinutes ?: 0
                val claimed = (prog?.isClaimed ?: false) || matchedInInventory
                val instanceId = prog?.dropInstanceId ?: "${session.userId}#$id#$dropId"

                TimedDropUi(
                    id = dropId,
                    name = dropName,
                    benefitId = benefitId,
                    benefitName = benefitName,
                    imageUrl = benefitImage,
                    requiredMinutes = reqMin,
                    currentMinutes = if (claimed && reqMin > 0) maxOf(curMin, reqMin) else curMin,
                    isClaimed = claimed,
                    dropInstanceId = instanceId,
                    startsAtEpochMs = dropStartMs,
                    endsAtEpochMs = dropEndMs,
                    requiredSubs = reqSubs,
                    benefits = benefits
                )
            }

            val gameId = detailGame?.get("id").asStr() ?: baseGame?.get("id").asStr()
            val rawBoxArt = detailGame?.get("boxArtURL").asStr()
                ?: baseGame?.get("boxArtURL").asStr()
                ?: gameId?.let { "https://static-cdn.jtvnw.net/ttv-boxart/$it-120x160.jpg" }
            val finalBoxArt = rawBoxArt
                ?.replace("{width}", "120")
                ?.replace("{height}", "160")

            val accountLink = detail?.get("accountLinkURL").asStr()
                ?: base["accountLinkURL"].asStr()

            result.add(
                DropCampaignUi(
                    id = id,
                    name = base["name"].asStr() ?: detail?.get("name").asStr() ?: "Campaign",
                    gameName = gameObj?.get("displayName").asStr()
                        ?: gameObj?.get("name").asStr()
                        ?: baseGame?.get("displayName").asStr()
                        ?: "Unknown Game",
                    gameSlug = gameObj?.get("slug").asStr()
                        ?: baseGame?.get("slug").asStr()
                        ?: "",
                    gameBoxArtUrl = finalBoxArt,
                    accountLinkUrl = accountLink,
                    status = base["status"].asStr() ?: "ACTIVE",
                    isAccountConnected = selfObj?.get("isAccountConnected").asBool() ?: true,
                    startsAtEpochMs = parseIsoTime(base["startAt"].asStr()),
                    endsAtEpochMs = parseIsoTime(base["endAt"].asStr()),
                    aclEnabled = aclEnabled,
                    allowedChannels = aclChannels,
                    drops = drops
                )
            )
        }

        return result.sortedWith(
            compareByDescending<DropCampaignUi> { it.isActive }
                .thenByDescending { it.hasUnclaimedDrops }
                .thenByDescending { it.hasTimeBasedDrops }
                .thenByDescending { it.isAccountConnected }
                .thenBy { it.endsAtEpochMs }
        )
    }

    suspend fun fetchDropProgressFromInventory(campaignId: String, dropId: String): DropProgressSnapshot? {
        return try {
            val invResp = gqlSingle("Inventory")
            val campaigns = invResp["data"].asObj()
                ?.get("currentUser").asObj()
                ?.get("inventory").asObj()
                ?.get("dropCampaignsInProgress").asArr()
                ?: return null

            for (cEl in campaigns) {
                val cObj = cEl.asObj() ?: continue
                if (cObj["id"].asStr() != campaignId) continue
                val drops = cObj["timeBasedDrops"].asArr() ?: continue
                for (dEl in drops) {
                    val dObj = dEl.asObj() ?: continue
                    if (dObj["id"].asStr() == dropId) {
                        val selfObj = dObj["self"].asObj()
                        return DropProgressSnapshot(
                            currentMinutes = selfObj?.get("currentMinutesWatched").asInt() ?: 0,
                            isClaimed = selfObj?.get("isClaimed").asBool() ?: false,
                            dropInstanceId = selfObj?.get("dropInstanceID").asStr()
                        )
                    }
                }
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidTwitchTokenException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun claimDropDetailed(dropInstanceId: String): ClaimDropStatus {
        val vars = buildJsonObject {
            put("input", buildJsonObject {
                put("dropInstanceID", dropInstanceId)
            })
        }
        val resp = gqlSingle("ClaimDrop", vars)
        val status = resp["data"].asObj()
            ?.get("claimDropRewards").asObj()
            ?.get("status").asStr()
        return when (status) {
            "ELIGIBLE_FOR_ALL" -> ClaimDropStatus.CLAIMED
            "DROP_INSTANCE_ALREADY_CLAIMED" -> ClaimDropStatus.ALREADY_CLAIMED
            else -> ClaimDropStatus.FAILED
        }
    }

    suspend fun claimDrop(dropInstanceId: String): Boolean =
        claimDropDetailed(dropInstanceId) != ClaimDropStatus.FAILED

    suspend fun fetchLiveStreamsForCampaign(campaign: DropCampaignUi): List<LiveStreamCandidate> {
        if (campaign.aclEnabled && campaign.allowedChannels.isNotEmpty()) {
            val candidates = mutableListOf<LiveStreamCandidate>()
            for (chunk in campaign.allowedChannels.chunked(15)) {
                val batch = chunk.map { ch ->
                    "GetStreamInfo" to buildJsonObject { put("channel", ch.login) }
                }
                val respList = gqlBatchAligned(batch)
                respList.forEachIndexed { idx, respObj ->
                    val userObj = respObj?.get("data").asObj()?.get("user").asObj() ?: return@forEachIndexed
                    val streamObj = userObj["stream"].asObj() ?: return@forEachIndexed
                    val bSettings = userObj["broadcastSettings"].asObj()
                    val gameName = bSettings?.get("game").asObj()?.get("displayName").asStr().orEmpty()
                    if (gameName.isNotBlank() && !gameName.equals(campaign.gameName, ignoreCase = true)) {
                        return@forEachIndexed
                    }
                    val ch = chunk.getOrNull(idx) ?: return@forEachIndexed
                    candidates.add(
                        LiveStreamCandidate(
                            channelId = userObj["id"].asStr() ?: ch.id,
                            channelLogin = ch.login,
                            displayName = ch.displayName,
                            broadcastId = streamObj["id"].asStr() ?: "",
                            gameName = gameName.ifBlank { campaign.gameName },
                            viewers = streamObj["viewersCount"].asInt() ?: 0,
                            title = bSettings?.get("title").asStr().orEmpty()
                        )
                    )
                }
            }
            return candidates.sortedByDescending { it.viewers }
        }

        if (campaign.gameSlug.isBlank()) return emptyList()
        val defaultOptions = GqlRegistry.get("GameDirectory")?.defaultVariables?.get("options").asObj()
        val mergedOptions = buildJsonObject {
            defaultOptions?.forEach { (k, v) -> put(k, v) }
            put("includeRestricted", buildJsonArray { add(JsonPrimitive("SUB_ONLY_LIVE")) })
            put("systemFilters", buildJsonArray { add(JsonPrimitive("DROPS_ENABLED")) })
            put("sort", "VIEWER_COUNT")
        }
        val vars = buildJsonObject {
            put("limit", 30)
            put("slug", campaign.gameSlug)
            put("options", mergedOptions)
        }
        val resp = gqlSingle("GameDirectory", vars)
        val edges = resp["data"].asObj()
            ?.get("game").asObj()
            ?.get("streams").asObj()
            ?.get("edges").asArr()
            .orEmpty()

        return edges.mapNotNull { edgeEl ->
            val node = edgeEl.asObj()?.get("node").asObj() ?: return@mapNotNull null
            val broadcaster = node["broadcaster"].asObj() ?: return@mapNotNull null
            val chId = broadcaster["id"].asStr() ?: return@mapNotNull null
            val login = broadcaster["login"].asStr() ?: return@mapNotNull null
            val disp = broadcaster["displayName"].asStr() ?: login
            val gName = node["game"].asObj()?.get("displayName").asStr() ?: campaign.gameName
            LiveStreamCandidate(
                channelId = chId,
                channelLogin = login,
                displayName = disp,
                broadcastId = node["id"].asStr() ?: "",
                gameName = gName,
                viewers = node["viewersCount"].asInt() ?: 0,
                title = node["title"].asStr().orEmpty()
            )
        }
    }

    suspend fun fetchChannelsAvailableCampaignIdsBatch(channelIds: List<String>): Map<String, Set<String>?> {
        if (channelIds.isEmpty()) return emptyMap()
        return try {
            val batch = channelIds.map { cid ->
                "AvailableDrops" to buildJsonObject { put("channelID", cid) }
            }
            val respList = gqlBatchAligned(batch)
            val result = linkedMapOf<String, Set<String>?>()
            channelIds.forEachIndexed { idx, cid ->
                val campaigns = respList.getOrNull(idx)
                    ?.get("data").asObj()
                    ?.get("channel").asObj()
                    ?.get("viewerDropCampaigns").asArr()
                result[cid] = campaigns?.mapNotNull { it.asObj()?.get("id").asStr() }?.toSet()
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidTwitchTokenException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun fetchChannelAvailableCampaignIds(channelId: String): Set<String>? {
        return try {
            val resp = gqlSingle("AvailableDrops", buildJsonObject { put("channelID", channelId) })
            val campaigns = resp["data"].asObj()
                ?.get("channel").asObj()
                ?.get("viewerDropCampaigns").asArr()
                ?: return null
            campaigns.mapNotNull { it.asObj()?.get("id").asStr() }.toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidTwitchTokenException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchCurrentDrop(channelId: String): CurrentDropProgress? {
        return try {
            val resp = gqlSingle("CurrentDrop", buildJsonObject { put("channelID", channelId) })
            val cur = resp["data"].asObj()
                ?.get("currentUser").asObj()
                ?.get("dropCurrentSession").asObj() ?: return null
            val dropId = cur["dropID"].asStr() ?: return null
            CurrentDropProgress(
                dropId = dropId,
                currentMinutes = cur["currentMinutesWatched"].asInt() ?: 0,
                requiredMinutes = cur["requiredMinutesWatched"].asInt() ?: 0
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidTwitchTokenException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getLowestStreamPlaylistUrl(channelLogin: String): String? = withContext(Dispatchers.IO) {
        try {
            val tokenResp = try {
                gqlSingle("PlaybackAccessToken", buildJsonObject { put("login", channelLogin) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidTwitchTokenException) {
                throw e
            } catch (_: Exception) {
                executeRawPlaybackTokenFallback(channelLogin)
            }

            val tokenData = tokenResp["data"].asObj()?.get("streamPlaybackAccessToken").asObj()
                ?: return@withContext null
            val value = tokenData["value"].asStr() ?: return@withContext null
            val signature = tokenData["signature"].asStr() ?: return@withContext null

            val encodedValue = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
            val masterUrl =
                "https://usher.ttvnw.net/api/channel/hls/$channelLogin.m3u8" +
                    "?sig=$signature&token=$encodedValue"

            val masterReq = Request.Builder()
                .url(masterUrl)
                .header("User-Agent", GqlRegistry.androidUserAgent)
                .get()
                .build()

            client.newCall(masterReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    log("Usher HTTP ${resp.code} для $channelLogin")
                    return@withContext null
                }
                if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) {
                    log("Поток $channelLogin недоступен: ${body.take(120)}")
                    return@withContext null
                }

                parseLowestBandwidthVariant(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidTwitchTokenException) {
            throw e
        } catch (e: Exception) {
            log("Ошибка получения потока $channelLogin: ${e.message ?: e::class.simpleName}")
            null
        }
    }

    private fun parseLowestBandwidthVariant(masterM3u8: String): String? {
        val lines = masterM3u8.lines().map { it.trim() }
        val variants = mutableListOf<Triple<Boolean, Long, String>>()
        val fallbackUrls = mutableListOf<String>()

        var lastBandwidth: Long? = null
        var lastIsAudioOnly = false

        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bwMatch = Regex("""BANDWIDTH=(\d+)""").find(line)
                lastBandwidth = bwMatch?.groupValues?.get(1)?.toLongOrNull()
                lastIsAudioOnly = line.contains("audio_only", ignoreCase = true)
            } else if (line.startsWith("http")) {
                fallbackUrls.add(line)
                if (lastBandwidth != null) {
                    variants.add(Triple(lastIsAudioOnly, lastBandwidth, line))
                }
                lastBandwidth = null
                lastIsAudioOnly = false
            }
        }

        if (variants.isNotEmpty()) {
            return variants.minWithOrNull(
                compareByDescending<Triple<Boolean, Long, String>> { it.first }
                    .thenBy { it.second }
            )?.third
        }
        return fallbackUrls.lastOrNull()
    }

    private suspend fun executeRawPlaybackTokenFallback(channelLogin: String): JsonObject {
        val rawPayload = buildJsonObject {
            put("operationName", "PlaybackAccessToken_Template")
            put(
                "query",
                """query PlaybackAccessToken_Template(${'$'}login: String!, ${'$'}isLive: Boolean!, ${'$'}vodID: ID!, ${'$'}isVod: Boolean!, ${'$'}playerType: String!) {
                  streamPlaybackAccessToken(channelName: ${'$'}login, params: {platform: "web", playerBackend: "mediaplayer", playerType: ${'$'}playerType}) @include(if: ${'$'}isLive) {
                    value signature authorization { isForbidden forbiddenReasonCode } __typename
                  }
                  videoPlaybackAccessToken(id: ${'$'}vodID, params: {platform: "web", playerBackend: "mediaplayer", playerType: ${'$'}playerType}) @include(if: ${'$'}isVod) {
                    value signature __typename
                  }
                }""".trimIndent()
            )
            put("variables", buildJsonObject {
                put("isLive", true)
                put("login", channelLogin)
                put("isVod", false)
                put("vodID", "")
                put("playerType", "site")
            })
        }.toString()
        return executeRawGql(rawPayload).asObj() ?: buildJsonObject {}
    }

    suspend fun sendWatchHeartbeat(playlistUrl: String, seenChunks: MutableSet<String>): Int = withContext(Dispatchers.IO) {
        try {
            for (attempt in 0..1) {
                val listReq = Request.Builder()
                    .url(playlistUrl)
                    .header("User-Agent", GqlRegistry.androidUserAgent)
                    .get()
                    .build()

                val chunks = client.newCall(listReq).execute().use { resp ->
                    if (resp.code >= 400) return@withContext -1
                    val text = resp.body?.string().orEmpty()
                    text.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .map { line ->
                            if (line.startsWith("http")) line
                            else playlistUrl.substringBeforeLast('/') + "/" + line
                        }
                        .toList()
                }

                if (chunks.isEmpty()) return@withContext -1

                val targetChunk = chunks.last()
                val headReq = Request.Builder()
                    .url(targetChunk)
                    .header("User-Agent", GqlRegistry.androidUserAgent)
                    .head()
                    .build()

                val headOk = try {
                    client.newCall(headReq).execute().use { headResp ->
                        headResp.code in 200..299
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }

                if (headOk) {
                    val freshCount = chunks.count { it !in seenChunks }.coerceAtLeast(1)
                    if (seenChunks.size > 150) {
                        seenChunks.retainAll(chunks.toSet())
                    }
                    seenChunks.addAll(chunks)
                    return@withContext freshCount
                }

                if (attempt == 0) {
                    delay(1000)
                }
            }
            -1
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            -1
        }
    }

    private fun parseIsoTime(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asStr(): String? {
        val prim = this as? JsonPrimitive ?: return null
        if (!prim.isString && prim.content == "null") return null
        return prim.contentOrNull
    }
    private fun JsonElement?.asInt(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonElement?.asBool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
}

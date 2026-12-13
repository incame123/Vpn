package com.example

import com.example.ads.UnityAdFlowPolicy
import com.example.ads.UnityAdShowOutcome
import com.example.ads.UnityAdsConfig
import com.example.data.local.PushDeliveryTracking
import com.example.data.provider.DirectoryFetchResult
import com.example.data.provider.RiseupLeapDirectoryFetcher
import com.example.data.provider.VpnGateDirectoryFetcher
import com.example.domain.model.ConnectionErrorCategory
import com.example.domain.model.ConnectionState
import com.example.domain.model.VpnProtocol
import com.example.domain.model.VpnServer
import com.example.domain.provider.ProviderRegistry
import com.example.domain.smart.RetryBackoffPolicy
import com.example.domain.smart.SmartAutoSelector
import com.example.notifications.PushCategory
import com.example.notifications.PushSlot
import com.example.notifications.VyroxEngagementNotificationEngine
import com.example.ui.screens.countryFlagEmoji
import com.example.ui.screens.formatDataSize
import com.example.ui.screens.formatDurationHms
import com.example.ui.screens.formatSpeedMbps
import com.example.vpn.OpenVpnConfigParser
import com.example.vpn.OvpnParseResult
import com.example.vpn.VpnConnectionBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class VyroxCoreUnitTest {

    private val sampleValidOvpn = """
        client
        dev tun
        proto udp
        remote vpn123456.opengw.net 1194
        resolv-retry infinite
        nobind
        persist-key
        persist-tun
        cipher AES-128-CBC
        <ca>
        -----BEGIN CERTIFICATE-----
        MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtest
        -----END CERTIFICATE-----
        </ca>
    """.trimIndent()

    // --- OpenVpnConfigParser tests ---

    @Test
    fun parseAndValidate_validUdpConfig_succeeds() {
        val result = OpenVpnConfigParser.parseAndValidate(sampleValidOvpn)
        assertTrue(result is OvpnParseResult.Valid)
        val valid = result as OvpnParseResult.Valid
        assertEquals("vpn123456.opengw.net", valid.remoteHost)
        assertEquals(1194, valid.port)
        assertEquals("UDP", valid.transport)
        assertEquals("tun", valid.deviceType)
        assertTrue(valid.hasEmbeddedCa)
        assertEquals("AES-128-CBC", valid.cipher)
    }

    @Test
    fun parseAndValidate_validTcpConfig_parsesTransportAndPort() {
        val tcpConfig = """
            client
            dev tun
            proto tcp-client
            remote jp-relay.opengw.net 443
            <ca>
            -----BEGIN CERTIFICATE-----
            TEST
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()

        val result = OpenVpnConfigParser.parseAndValidate(tcpConfig)
        assertTrue(result is OvpnParseResult.Valid)
        val valid = result as OvpnParseResult.Valid
        assertEquals("jp-relay.opengw.net", valid.remoteHost)
        assertEquals(443, valid.port)
        assertEquals("TCP", valid.transport)
    }

    @Test
    fun parseAndValidate_rejectsBlankMissingRemoteDevTapMissingCaAndScripts() {
        assertTrue(OpenVpnConfigParser.parseAndValidate("   \n ") is OvpnParseResult.Invalid)
        assertTrue(OpenVpnConfigParser.parseAndValidate("client\ndev tun\n<ca>X</ca>") is OvpnParseResult.Invalid)
        assertTrue(OpenVpnConfigParser.parseAndValidate(sampleValidOvpn.replace("dev tun", "dev tap")) is OvpnParseResult.Invalid)
        assertTrue(OpenVpnConfigParser.parseAndValidate("client\ndev tun\nremote vpn.example.org 1194") is OvpnParseResult.Invalid)
        assertTrue(OpenVpnConfigParser.parseAndValidate("$sampleValidOvpn\nscript-security 2\nup /bin/sh") is OvpnParseResult.Invalid)
        assertTrue(OpenVpnConfigParser.parseAndValidate("$sampleValidOvpn\nplugin /usr/lib/evil.so") is OvpnParseResult.Invalid)
    }

    @Test
    fun sanitizeForOpenVpn3_addsDataCiphersFallbackAndNormalizesTcp() {
        val raw = "$sampleValidOvpn\nroute-delay 2\nroute-method exe\nblock-outside-dns".replace("proto udp", "proto tcp")
        val sanitized = OpenVpnConfigParser.sanitizeForOpenVpn3(raw)
        assertFalse(sanitized.contains("route-delay"))
        assertFalse(sanitized.contains("route-method"))
        assertFalse(sanitized.contains("resolv-retry"))
        assertFalse(sanitized.contains("block-outside-dns"))
        assertTrue(sanitized.contains("proto tcp-client"))
        assertTrue(sanitized.contains("data-ciphers "))
        assertTrue(sanitized.contains("data-ciphers-fallback AES-128-CBC"))
        assertTrue(sanitized.contains("<ca>"))
    }

    // --- ProviderRegistry tests ---

    @Test
    fun providerRegistry_enforcesApprovalGate() {
        assertTrue(ProviderRegistry.isProviderApproved(ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL))
        assertTrue(ProviderRegistry.isProviderApproved(ProviderRegistry.PROVIDER_RISEUP_LEAP))
        assertFalse(ProviderRegistry.isProviderApproved(ProviderRegistry.PROVIDER_COMMERCIAL_UNVERIFIED))
        assertFalse(ProviderRegistry.isProviderApproved("unknown_provider"))
    }

    @Test
    fun riseupLeapFetcher_extractsCertKeyAndParsesManifest() {
        val fetcher = RiseupLeapDirectoryFetcher()
        val bundle = """
            -----BEGIN RSA PRIVATE KEY-----
            TESTKEYDATA
            -----END RSA PRIVATE KEY-----
            -----BEGIN CERTIFICATE-----
            TESTCERTDATA
            -----END CERTIFICATE-----
        """.trimIndent()
        val extracted = fetcher.extractCertAndKey(bundle)
        assertNotNull(extracted)

        val manifest = """
            {
              "gateways": [
                {
                  "host": "vpn01-sea.riseup.net",
                  "ip_address": "198.252.153.26",
                  "location": "seattle",
                  "capabilities": {
                    "transport": [
                      {"type": "openvpn", "protocols": ["tcp", "udp"], "ports": ["80", "443", "1194"]}
                    ]
                  }
                }
              ],
              "locations": {
                "seattle": {"country_code": "US", "name": "Seattle, WA"}
              },
              "openvpn_configuration": {"cipher": "AES-256-GCM", "auth": "SHA512"}
            }
        """.trimIndent()
        val ca = "-----BEGIN CERTIFICATE-----\nTESTCA\n-----END CERTIFICATE-----"
        val res = fetcher.parseEipServiceJson(manifest, ca, extracted!!.first, extracted.second)
        assertTrue(res is DirectoryFetchResult.Success)
        val ok = res as DirectoryFetchResult.Success
        assertEquals(1, ok.validServers.size)
        val srv = ok.validServers.first().server
        assertEquals("US", srv.countryCode)
        assertEquals("United States · Seattle, WA", srv.name)
        assertEquals("United States · Seattle, WA", srv.publicDisplayName)
        assertNull(srv.logPolicy)
        assertNull(srv.operatorName)
        assertEquals("TCP", srv.transport)
        assertEquals(443, srv.port)
        assertEquals(ProviderRegistry.PROVIDER_RISEUP_LEAP, srv.providerId)
        assertTrue(srv.isApprovedProvider)
    }

    // --- VpnGateDirectoryFetcher CSV parsing tests ---

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun vpnGateFetcher_parsesLiveCsvFormatAndSkipsInvalidRows() {
        val encodedValid = Base64.Default.encode(sampleValidOvpn.encodeToByteArray())
        val encodedInvalidTap = Base64.Default.encode("client\ndev tap\nremote bad.host 1194".encodeToByteArray())

        val csv = """
            *vpn_servers
            #HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64
            vpn123456,203.0.113.10,850000,32,65000000,Japan,JP,24,86400000,1200,900000000,2weeks,University Volunteer,,${encodedValid}
            badrelay,198.51.100.5,1000,50,1000000,Germany,DE,5,3600000,10,1000,2weeks,BadOp,,${encodedInvalidTap}
            shortline,only,three
            *
        """.trimIndent()

        val fetcher = VpnGateDirectoryFetcher()
        val result = fetcher.parseVpnGateCsv(csv, nowEpochMs = 1_700_000_000_000L)
        assertTrue(result is DirectoryFetchResult.Success)
        val success = result as DirectoryFetchResult.Success

        assertEquals(1, success.validServers.size)
        assertEquals(2, success.skippedInvalidCount)

        val parsed = success.validServers.first().server
        assertEquals("JP", parsed.countryCode)
        assertEquals("Japan", parsed.countryName)
        assertEquals("Japan #1", parsed.name)
        assertEquals("Japan #1", parsed.publicDisplayName)
        assertEquals("vpn123456.opengw.net", parsed.hostname)
        assertEquals(1194, parsed.port)
        assertEquals("UDP", parsed.transport)
        assertEquals(32, parsed.reportedPingMs)
        assertEquals(850000L, parsed.qualityScore)
        assertEquals(24, parsed.activeSessions)
        assertNull(parsed.logPolicy)
        assertNull(parsed.operatorName)
        assertTrue(parsed.isApprovedProvider)
        assertTrue(parsed.hasValidConfig)
        assertNull(parsed.measuredPingMs) // Device ping is never fabricated from CSV
    }

    @Test
    fun publicDisplayName_stripsInternalHostnamesAndIps() {
        val leakyCachedServer = makeServer(id = "legacy_1", countryCode = "JP").copy(
            countryName = "Japan",
            name = "Japan · public-vpn-132"
        )
        assertEquals("Japan", leakyCachedServer.publicDisplayName)

        val ipServer = makeServer(id = "legacy_2", countryCode = "DE").copy(
            countryName = "Germany",
            name = "198.51.100.42"
        )
        assertEquals("Germany", ipServer.publicDisplayName)

        val cleanServer = makeServer(id = "clean_1", countryCode = "FR").copy(
            countryName = "France",
            name = "France · Paris"
        )
        assertEquals("France · Paris", cleanServer.publicDisplayName)
    }

    @Test
    fun vpnGateFetcher_rejectsUnrecognizedPayload() {
        val fetcher = VpnGateDirectoryFetcher()
        val result = fetcher.parseVpnGateCsv("<html><body>Error 503</body></html>")
        assertTrue(result is DirectoryFetchResult.Error)
        assertNotNull((result as DirectoryFetchResult.Error).message)
    }

    // --- SmartAutoSelector tests ---

    private fun makeServer(
        id: String,
        countryCode: String = "JP",
        providerId: String = ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL,
        isApprovedProvider: Boolean = true,
        protocol: VpnProtocol = VpnProtocol.OPENVPN,
        hasValidConfig: Boolean = true,
        isAvailable: Boolean = true,
        measuredPingMs: Int? = 40,
        reportedPingMs: Int? = 45,
        qualityScore: Long = 500_000L,
        loadPercent: Int? = 30,
        uptimePercent: Int? = 95,
        expiresAtEpochMs: Long? = null
    ): VpnServer = VpnServer(
        id = id,
        providerId = providerId,
        providerName = "VPN Gate Academic Relay",
        name = "$countryCode · $id",
        countryCode = countryCode,
        countryName = countryCode,
        hostname = "$id.opengw.net",
        protocol = protocol,
        isAvailable = isAvailable,
        measuredPingMs = measuredPingMs,
        reportedPingMs = reportedPingMs,
        qualityScore = qualityScore,
        uptimePercent = uptimePercent,
        loadPercent = loadPercent,
        expiresAtEpochMs = expiresAtEpochMs,
        isApprovedProvider = isApprovedProvider,
        hasValidConfig = hasValidConfig
    )

    @Test
    fun smartAutoSelector_filtersIneligibleServersStrictly() {
        val now = 1_700_000_000_000L
        val servers = listOf(
            makeServer(id = "good", measuredPingMs = 35),
            makeServer(id = "high_ping_bad", measuredPingMs = 480),
            makeServer(id = "unapproved_flag", isApprovedProvider = false),
            makeServer(id = "blocked_provider", providerId = ProviderRegistry.PROVIDER_COMMERCIAL_UNVERIFIED),
            makeServer(id = "l2tp_unimplemented", protocol = VpnProtocol.L2TP_IPSEC),
            makeServer(id = "invalid_config", hasValidConfig = false),
            makeServer(id = "unavailable", isAvailable = false),
            makeServer(id = "expired", expiresAtEpochMs = now - 1_000L)
        )

        val eligible = SmartAutoSelector.filterEligible(servers, nowEpochMs = now)
        assertEquals(listOf("good"), eligible.map { it.id })
    }

    @Test
    fun smartAutoSelector_ranksByStrictLowestPingAndPreferredCountry() {
        val now = 1_700_000_000_000L
        val servers = listOf(
            makeServer(id = "no_ping_de", countryCode = "DE", measuredPingMs = null, reportedPingMs = null),
            makeServer(id = "reported_15_us", countryCode = "US", measuredPingMs = null, reportedPingMs = 15),
            makeServer(id = "slow_120_us", countryCode = "US", measuredPingMs = 120),
            makeServer(id = "fast_38_us", countryCode = "US", measuredPingMs = 38),
            makeServer(id = "measured_18_jp", countryCode = "JP", measuredPingMs = 18)
        )

        val rankedGlobal = SmartAutoSelector.rankCandidates(servers, preferredCountryCode = "", nowEpochMs = now)
        assertEquals(
            listOf("reported_15_us", "measured_18_jp", "fast_38_us", "slow_120_us", "no_ping_de"),
            rankedGlobal.map { it.id }
        )

        val rankedPreferUs = SmartAutoSelector.rankCandidates(servers, preferredCountryCode = "US", nowEpochMs = now)
        assertEquals(
            listOf("reported_15_us", "fast_38_us", "slow_120_us", "measured_18_jp", "no_ping_de"),
            rankedPreferUs.map { it.id }
        )

        val failoverPick = SmartAutoSelector.pickBestServer(
            servers = servers,
            excludedServerIds = setOf("reported_15_us"),
            nowEpochMs = now
        )
        assertEquals("measured_18_jp", failoverPick?.id)
    }

    // --- RetryBackoffPolicy tests ---

    @Test
    fun retryBackoffPolicy_enforcesBoundsAndExponentialDelay() {
        assertTrue(RetryBackoffPolicy.shouldRetry(attempt = 1, autoReconnectEnabled = true, isRecoverable = true))
        assertTrue(RetryBackoffPolicy.shouldRetry(attempt = 4, autoReconnectEnabled = true, isRecoverable = true))
        assertFalse(RetryBackoffPolicy.shouldRetry(attempt = 5, autoReconnectEnabled = true, isRecoverable = true))
        assertFalse(RetryBackoffPolicy.shouldRetry(attempt = 1, autoReconnectEnabled = false, isRecoverable = true))
        assertFalse(RetryBackoffPolicy.shouldRetry(attempt = 1, autoReconnectEnabled = true, isRecoverable = false))

        assertEquals(800L, RetryBackoffPolicy.nextDelayMs(1))
        assertEquals(1_600L, RetryBackoffPolicy.nextDelayMs(2))
        assertEquals(3_200L, RetryBackoffPolicy.nextDelayMs(3))
        assertEquals(6_400L, RetryBackoffPolicy.nextDelayMs(4))
        assertEquals(8_000L, RetryBackoffPolicy.nextDelayMs(5))
    }

    // --- Formatting & VpnConnectionBus tests ---

    @Test
    fun formattersAndFlags_produceExpectedOutput() {
        assertEquals("00:00:00", formatDurationHms(0))
        assertEquals("01:02:03", formatDurationHms(3723))
        assertEquals("0.0 Mbps", formatSpeedMbps(0))
        assertEquals("8.0 Mbps", formatSpeedMbps(1_000_000))
        assertEquals("512 KB", formatDataSize(512 * 1024))
        assertEquals("2.5 MB", formatDataSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("🇯🇵", countryFlagEmoji("JP"))
        assertEquals("🌐", countryFlagEmoji("INVALID"))
    }

    @Test
    fun vpnConnectionBus_tracksActiveAndPreservesFailedState() {
        val server = makeServer(id = "jp1")
        VpnConnectionBus.updateState(ConnectionState.Disconnected)
        assertFalse(VpnConnectionBus.isServiceActive)

        VpnConnectionBus.updateState(ConnectionState.Connecting(server = server, stageLabel = "Negotiating TLS…"))
        assertTrue(VpnConnectionBus.isServiceActive)

        VpnConnectionBus.updateState(
            ConnectionState.Failed(category = ConnectionErrorCategory.CONNECTION_TIMEOUT, server = server)
        )
        assertFalse(VpnConnectionBus.isServiceActive)

        VpnConnectionBus.markServiceStopped()
        assertTrue(VpnConnectionBus.state.value is ConnectionState.Failed)

        VpnConnectionBus.updateState(ConnectionState.Disconnected)
    }

    @Test
    fun openVpnServiceHelpers_normalizeRoutesAndMapErrors() {
        assertEquals("10.8.0.0", com.example.vpn.VyroxOpenVpnService.normalizeRouteAddress("10.8.0.5", 24, ipv6 = false))
        assertEquals("0.0.0.0", com.example.vpn.VyroxOpenVpnService.normalizeRouteAddress("192.168.1.1", 0, ipv6 = false))
        assertEquals(
            ConnectionErrorCategory.CONNECTION_TIMEOUT,
            com.example.vpn.VyroxOpenVpnService.mapNativeErrorCategory("CONNECTION_TIMEOUT")
        )
        assertEquals(
            ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG,
            com.example.vpn.VyroxOpenVpnService.mapNativeErrorCategory("CERT_VERIFY_FAIL")
        )

        val server = makeServer(id = "bridge1")
        com.example.vpn.VpnSessionBridge.setConnectRequest(
            com.example.vpn.VpnConnectRequest(server, sampleValidOvpn, attempt = 1, maxAttempts = 5)
        )
        val consumed = com.example.vpn.VpnSessionBridge.consumeConnectRequest()
        assertEquals("bridge1", consumed?.server?.id)
        assertNull(com.example.vpn.VpnSessionBridge.consumeConnectRequest())

        val vpnGateTls = com.example.vpn.VyroxOpenVpnService.resolveTlsSettings(
            ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL
        )
        assertEquals("insecure", vpnGateTls.tlsCertProfileOverride)
        assertEquals("tls_1_0", vpnGateTls.tlsVersionMinOverride)

        val riseupTls = com.example.vpn.VyroxOpenVpnService.resolveTlsSettings(
            ProviderRegistry.PROVIDER_RISEUP_LEAP
        )
        assertEquals("", riseupTls.tlsCertProfileOverride)
        assertEquals("", riseupTls.tlsVersionMinOverride)
    }

    @Test
    fun engagementNotifications_respectDailyCapMorningGreetingInactivityAndFeatureTips() {
        val now = 1_700_000_000_000L
        val todayKey = VyroxEngagementNotificationEngine.dayKeyForEpoch(now)

        // 1. Active user in morning gets Good Morning greeting
        val activeMorning = VyroxEngagementNotificationEngine.selectNotification(
            slot = PushSlot.MORNING,
            tracking = PushDeliveryTracking(
                dailyPushEnabled = true,
                lastAppOpenEpochMs = now - 3_600_000L, // opened 1 hour ago
                sentCountForDay = 0,
                sentDayKey = todayKey,
                nextTipIndex = 0
            ),
            nowEpochMs = now
        )
        assertNotNull(activeMorning)
        assertEquals(PushCategory.MORNING_GREETING, activeMorning?.category)

        // 2. Inactive user (>24h) in morning gets inactivity reminder
        val inactiveMorning = VyroxEngagementNotificationEngine.selectNotification(
            slot = PushSlot.MORNING,
            tracking = PushDeliveryTracking(
                dailyPushEnabled = true,
                lastAppOpenEpochMs = now - (30L * 3_600_000L), // 30 hours ago
                sentCountForDay = 0,
                sentDayKey = todayKey,
                nextTipIndex = 1
            ),
            nowEpochMs = now
        )
        assertNotNull(inactiveMorning)
        assertEquals(PushCategory.INACTIVITY_REMINDER, inactiveMorning?.category)

        // 3. Evening slot sends rotating feature tip
        val eveningTip = VyroxEngagementNotificationEngine.selectNotification(
            slot = PushSlot.EVENING,
            tracking = PushDeliveryTracking(
                dailyPushEnabled = true,
                lastAppOpenEpochMs = now - 2_000_000L,
                lastPushSentEpochMs = now - (10L * 3_600_000L),
                sentCountForDay = 1,
                sentDayKey = todayKey,
                nextTipIndex = 2
            ),
            nowEpochMs = now
        )
        assertNotNull(eveningTip)
        assertEquals(PushCategory.FEATURE_TIP, eveningTip?.category)
        assertEquals(3, eveningTip?.nextTipIndex)

        // 4. Daily cap (2/day) blocks 3rd notification on the same day
        val blockedByCap = VyroxEngagementNotificationEngine.selectNotification(
            slot = PushSlot.EVENING,
            tracking = PushDeliveryTracking(
                dailyPushEnabled = true,
                sentCountForDay = 2,
                sentDayKey = todayKey
            ),
            nowEpochMs = now
        )
        assertNull(blockedByCap)

        // 5. Disabled toggle blocks all scheduled pushes
        val disabled = VyroxEngagementNotificationEngine.selectNotification(
            slot = PushSlot.MORNING,
            tracking = PushDeliveryTracking(dailyPushEnabled = false),
            nowEpochMs = now
        )
        assertNull(disabled)
    }

    // --- Unity Ads Configuration & Flow Policy Tests ---

    @Test
    fun unityAdsConfig_preservesExactGameIdPlacementsAndLiveMode() {
        assertEquals("6240399", UnityAdsConfig.GAME_ID)
        assertEquals("Banner_Android", UnityAdsConfig.BANNER_AD_UNIT_ID)
        assertEquals("Interstitial_Android", UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID)
        assertEquals("Rewarded_Android", UnityAdsConfig.REWARDED_AD_UNIT_ID)
        assertFalse(UnityAdsConfig.TEST_MODE)
    }

    @Test
    fun unityAdFlowPolicy_enforcesConnectInterstitialAndDisconnectRewardedRules() {
        // Post-connect Interstitial: only SKIPPED disconnects the VPN; COMPLETED or UNAVAILABLE keeps VPN active
        assertTrue(UnityAdFlowPolicy.shouldDisconnectAfterConnectInterstitial(UnityAdShowOutcome.SKIPPED))
        assertFalse(UnityAdFlowPolicy.shouldDisconnectAfterConnectInterstitial(UnityAdShowOutcome.COMPLETED))
        assertFalse(UnityAdFlowPolicy.shouldDisconnectAfterConnectInterstitial(UnityAdShowOutcome.UNAVAILABLE))

        // Disconnect Rewarded Ad: only SKIPPED auto-reconnects the VPN; COMPLETED or UNAVAILABLE stays disconnected
        assertTrue(UnityAdFlowPolicy.shouldReconnectAfterDisconnectRewarded(UnityAdShowOutcome.SKIPPED))
        assertFalse(UnityAdFlowPolicy.shouldReconnectAfterDisconnectRewarded(UnityAdShowOutcome.COMPLETED))
        assertFalse(UnityAdFlowPolicy.shouldReconnectAfterDisconnectRewarded(UnityAdShowOutcome.UNAVAILABLE))

        // Interstitial close (X) after >= 4.5s counts as COMPLETED so VPN stays connected
        assertEquals(
            UnityAdShowOutcome.COMPLETED,
            UnityAdFlowPolicy.classifyShowCompletion(isRewarded = false, sdkCompleted = false, watchedMs = 5_200L)
        )
        // Immediate premature abort (< 4.5s) on Interstitial counts as SKIPPED
        assertEquals(
            UnityAdShowOutcome.SKIPPED,
            UnityAdFlowPolicy.classifyShowCompletion(isRewarded = false, sdkCompleted = false, watchedMs = 1_200L)
        )
        // Rewarded ad strictly requires SDK COMPLETED regardless of elapsed time
        assertEquals(
            UnityAdShowOutcome.SKIPPED,
            UnityAdFlowPolicy.classifyShowCompletion(isRewarded = true, sdkCompleted = false, watchedMs = 10_000L)
        )
        assertEquals(
            UnityAdShowOutcome.COMPLETED,
            UnityAdFlowPolicy.classifyShowCompletion(isRewarded = true, sdkCompleted = true, watchedMs = 15_000L)
        )
    }
}

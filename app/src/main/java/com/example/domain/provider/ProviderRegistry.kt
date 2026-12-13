package com.example.domain.provider

import com.example.domain.model.ProviderIntegrationRecord
import com.example.domain.model.ProviderPermissionStatus
import com.example.domain.model.VpnProtocol

/**
 * Central Provider Integration Registry.
 * Only officially verified, non-commercial, third-party-permitted open directories are enabled.
 */
object ProviderRegistry {

    const val PROVIDER_VPNGATE_OFFICIAL = "vpngate_tsukuba_csv_api"
    const val PROVIDER_RISEUP_LEAP = "riseup_leap_public_api"
    const val PROVIDER_COMMERCIAL_UNVERIFIED = "commercial_third_party_blocked"

    val records: List<ProviderIntegrationRecord> = listOf(
        ProviderIntegrationRecord(
            providerId = PROVIDER_RISEUP_LEAP,
            providerName = "RiseupVPN (LEAP Public OpenVPN API)",
            officialDocsUrl = "https://riseup.net/en/vpn",
            permittedUseSummary = "Donation-funded, open-source LEAP/Bitmask privacy network publishing an unauthenticated public gateway manifest (eip-service.json) and short-lived client certificates for OpenVPN clients.",
            permissionStatus = ProviderPermissionStatus.APPROVED,
            supportedProtocols = listOf(VpnProtocol.OPENVPN),
            discoveryMethod = "Official LEAP HTTPS Manifest (https://api.black.riseup.net/3/config/eip-service.json)",
            configRetrievalMethod = "Automatic CA + short-lived client certificate retrieval encrypted locally via Android Keystore",
            authRequirement = "No user account or login required (short-lived anonymous client cert)",
            loggingDisclosure = "RiseupVPN publishes a strict zero-IP-logging privacy policy; donation-supported solidarity service for non-commercial personal privacy use.",
            rateLimitDescription = "Cached locally in Room with automatic 15-minute refresh interval and 30-second manual cooldown.",
            lastTermsReviewDate = "2026-12-12",
            enabled = true
        ),
        ProviderIntegrationRecord(
            providerId = PROVIDER_VPNGATE_OFFICIAL,
            providerName = "VPN Gate Academic Relay (University of Tsukuba)",
            officialDocsUrl = "https://www.vpngate.net/en/",
            permittedUseSummary = "Public academic research project that explicitly invites developers to use its official CSV feed to build non-commercial VPN Gate client apps without accounts or ads.",
            permissionStatus = ProviderPermissionStatus.APPROVED,
            supportedProtocols = listOf(VpnProtocol.OPENVPN),
            discoveryMethod = "Official HTTPS CSV Directory (https://www.vpngate.net/api/iphone/)",
            configRetrievalMethod = "Base64-decoded inline OpenVPN (.ovpn) profiles encrypted locally via Android Keystore",
            authRequirement = "No user account or API key required (embedded volunteer relay certificates)",
            loggingDisclosure = "Volunteer relays operated by third-party individuals; VPN Gate retains anti-abuse connection logs (typically 2 weeks) per academic project policy.",
            rateLimitDescription = "Minimum 30-second cooldown between automatic refreshes with 15-minute local Room cache.",
            lastTermsReviewDate = "2026-12-12",
            enabled = true
        ),
        ProviderIntegrationRecord(
            providerId = PROVIDER_COMMERCIAL_UNVERIFIED,
            providerName = "Unapproved Commercial APIs (Blocked)",
            officialDocsUrl = "N/A",
            permittedUseSummary = "Commercial VPN providers that prohibit unauthenticated third-party client wrappers or server redistribution are permanently excluded.",
            permissionStatus = ProviderPermissionStatus.NOT_APPROVED,
            supportedProtocols = emptyList(),
            discoveryMethod = "Disabled",
            configRetrievalMethod = "Disabled",
            authRequirement = "Not Authorized",
            loggingDisclosure = "Not applicable — provider is permanently blocked.",
            rateLimitDescription = "Disabled",
            lastTermsReviewDate = "2026-12-12",
            enabled = false
        )
    )

    fun isProviderApproved(providerId: String): Boolean {
        val record = records.firstOrNull { it.providerId == providerId } ?: return false
        return record.enabled && record.permissionStatus == ProviderPermissionStatus.APPROVED
    }
}

package com.example.vpn

/**
 * Result of strict OpenVPN (.ovpn) profile parsing and security validation.
 * Never exposes private keys or certificate contents in error messages or summaries.
 */
sealed interface OvpnParseResult {
    data class Valid(
        val remoteHost: String,
        val port: Int,
        val transport: String, // "UDP" or "TCP"
        val deviceType: String, // "tun"
        val hasEmbeddedCa: Boolean,
        val hasClientCertAndKey: Boolean,
        val requiresUserPass: Boolean,
        val cipher: String?
    ) : OvpnParseResult

    data class Invalid(val reason: String) : OvpnParseResult
}

object OpenVpnConfigParser {

    private val forbiddenDirectives = setOf(
        "script-security",
        "up",
        "down",
        "route-up",
        "ipchange",
        "client-connect",
        "learn-address",
        "auth-user-pass-verify",
        "plugin"
    )

    fun parseAndValidate(rawOvpn: String): OvpnParseResult {
        if (rawOvpn.isBlank()) {
            return OvpnParseResult.Invalid("OpenVPN configuration payload is empty.")
        }
        if (rawOvpn.length > 256 * 1024) {
            return OvpnParseResult.Invalid("OpenVPN configuration exceeds maximum safe size.")
        }

        var remoteHost: String? = null
        var remotePort: Int? = null
        var globalPort: Int? = null
        var transport = "UDP"
        var deviceType = "tun"
        var requiresUserPass = false
        var cipher: String? = null
        var inInlineBlock = false

        val lines = rawOvpn.lineSequence()
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                continue
            }
            if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
                inInlineBlock = !trimmed.startsWith("</")
                continue
            }
            if (inInlineBlock) continue

            val tokens = trimmed.split(Regex("\\s+"))
            val directive = tokens.firstOrNull()?.lowercase() ?: continue

            if (directive in forbiddenDirectives) {
                return OvpnParseResult.Invalid(
                    "Unsafe script or plugin directive ($directive) is not permitted."
                )
            }

            when (directive) {
                "remote" -> {
                    if (tokens.size >= 2 && remoteHost == null) {
                        val candidateHost = tokens[1]
                        if (isValidHost(candidateHost)) {
                            remoteHost = candidateHost
                        }
                        if (tokens.size >= 3) {
                            remotePort = tokens[2].toIntOrNull()
                        }
                        if (tokens.size >= 4) {
                            transport = normalizeTransport(tokens[3])
                        }
                    }
                }
                "port" -> {
                    if (tokens.size >= 2) {
                        globalPort = tokens[1].toIntOrNull()
                    }
                }
                "proto" -> {
                    if (tokens.size >= 2) {
                        transport = normalizeTransport(tokens[1])
                    }
                }
                "dev" -> {
                    if (tokens.size >= 2) {
                        deviceType = tokens[1].lowercase()
                    }
                }
                "auth-user-pass" -> requiresUserPass = true
                "cipher", "data-ciphers" -> {
                    if (tokens.size >= 2) cipher = tokens[1]
                }
            }
        }

        val host = remoteHost
            ?: return OvpnParseResult.Invalid("No valid 'remote' server address found in configuration.")

        val resolvedPort = remotePort ?: globalPort ?: 1194
        if (resolvedPort !in 1..65535) {
            return OvpnParseResult.Invalid("Invalid server port ($resolvedPort).")
        }

        if (!deviceType.startsWith("tun")) {
            return OvpnParseResult.Invalid("Android VpnService only supports 'dev tun' interfaces.")
        }

        val hasCa = rawOvpn.contains("<ca>", ignoreCase = true) &&
            rawOvpn.contains("</ca>", ignoreCase = true)
        val hasCert = rawOvpn.contains("<cert>", ignoreCase = true) &&
            rawOvpn.contains("</cert>", ignoreCase = true)
        val hasKey = rawOvpn.contains("<key>", ignoreCase = true) &&
            rawOvpn.contains("</key>", ignoreCase = true)

        if (!hasCa) {
            return OvpnParseResult.Invalid("Inline CA certificate (<ca>) is missing.")
        }

        return OvpnParseResult.Valid(
            remoteHost = host,
            port = resolvedPort,
            transport = transport,
            deviceType = "tun",
            hasEmbeddedCa = hasCa,
            hasClientCertAndKey = hasCert && hasKey,
            requiresUserPass = requiresUserPass,
            cipher = cipher
        )
    }

    /**
     * Normalizes VPN Gate (SoftEther) and standard OpenVPN 2.x configs for broad OpenVPN 3
     * compatibility (including AES-128-CBC / SHA-1 relays) without injecting unsafe script directives.
     */
    fun sanitizeForOpenVpn3(rawOvpn: String): String {
        val output = StringBuilder()
        var inInlineBlock = false
        var detectedCipher: String? = null
        var hasDataCiphers = false
        var hasDataCiphersFallback = false
        var isTcpTransport = false

        // First pass: inspect transport and cipher directives
        for (rawLine in rawOvpn.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
                inInlineBlock = !trimmed.startsWith("</")
                continue
            }
            if (inInlineBlock || trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                continue
            }
            val tokens = trimmed.split(Regex("\\s+"))
            val directive = tokens.firstOrNull()?.lowercase().orEmpty()
            when (directive) {
                "proto" -> if (tokens.getOrNull(1)?.startsWith("tcp", ignoreCase = true) == true) {
                    isTcpTransport = true
                }
                "remote" -> if (tokens.getOrNull(3)?.startsWith("tcp", ignoreCase = true) == true) {
                    isTcpTransport = true
                }
                "cipher" -> if (tokens.size >= 2) detectedCipher = tokens[1]
                "data-ciphers" -> hasDataCiphers = true
                "data-ciphers-fallback" -> hasDataCiphersFallback = true
            }
        }

        // Second pass: filter incompatible directives & normalize lines
        inInlineBlock = false
        for (rawLine in rawOvpn.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
                inInlineBlock = !trimmed.startsWith("</")
                output.appendLine(trimmed)
                continue
            }
            if (inInlineBlock) {
                output.appendLine(trimmed)
                continue
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) continue
            val tokens = trimmed.split(Regex("\\s+"))
            val directive = tokens.firstOrNull()?.lowercase().orEmpty()

            // Remove deprecated OpenVPN 2 / Windows-only directives that cause OpenVPN 3 rejections
            if (directive in openVpn3IncompatibleDirectives) continue
            if (directive == "explicit-exit-notify" && isTcpTransport) continue
            if (directive == "proto" && tokens.getOrNull(1)?.equals("tcp", ignoreCase = true) == true) {
                output.appendLine("proto tcp-client")
                continue
            }
            output.appendLine(trimmed)
        }

        // Ensure OpenVPN 3 allows legacy CBC ciphers advertised by SoftEther / VPN Gate servers
        if (!hasDataCiphers) {
            val cipherList = buildList {
                if (!detectedCipher.isNullOrBlank()) add(detectedCipher)
                add("AES-256-GCM")
                add("AES-128-GCM")
                add("CHACHA20-POLY1305")
                add("AES-128-CBC")
                add("AES-256-CBC")
            }.distinct().joinToString(":")
            output.appendLine("data-ciphers $cipherList")
        }
        if (!hasDataCiphersFallback && !detectedCipher.isNullOrBlank()) {
            output.appendLine("data-ciphers-fallback $detectedCipher")
        }

        return output.toString()
    }

    private val openVpn3IncompatibleDirectives = setOf(
        "route-delay",
        "route-method",
        "resolv-retry",
        "register-dns",
        "block-outside-dns",
        "persist-local-ip",
        "persist-remote-ip",
        "sndbuf",
        "rcvbuf",
        "fast-io",
        "tun-mtu-extra"
    )

    private fun normalizeTransport(raw: String): String {
        return when {
            raw.startsWith("tcp", ignoreCase = true) -> "TCP"
            else -> "UDP"
        }
    }

    private fun isValidHost(host: String): Boolean {
        if (host.isBlank() || host.length > 253) return false
        return host.matches(Regex("^[a-zA-Z0-9._:-]+$"))
    }
}

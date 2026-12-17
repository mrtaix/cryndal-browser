/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser.ui.player

import android.net.Uri
import java.util.Locale

internal fun resolvePlayerOrigin(referer: String, explicitOrigin: String = ""): String {
    if (explicitOrigin.isNotBlank()) return explicitOrigin.trim().trimEnd('/')
    if (referer.isBlank()) return ""
    return try {
        val ru = Uri.parse(referer)
        val scheme = ru.scheme?.lowercase(Locale.US) ?: "https"
        val rawHost = ru.host
        if (rawHost.isNullOrEmpty()) {
            ""
        } else {
            val host = if (':' in rawHost && !rawHost.startsWith("[")) "[$rawHost]" else rawHost
            val port = ru.port
            if (port > 0 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        }
    } catch (_: Exception) {
        ""
    }
}

internal fun buildPlayerHeaders(
    cookie: String,
    referer: String,
    origin: String,
    extraHeaders: Map<String, String> = emptyMap()
): HashMap<String, String> {
    val headers = HashMap<String, String>()
    val skip = setOf(
        "cookie", "referer", "origin", "user-agent", "host", "range", "accept", "accept-encoding",
        "connection", "content-length", "if-range", "if-none-match", "if-modified-since"
    )
    for ((k, v) in extraHeaders) {
        if (k.isBlank() || v.isBlank()) continue
        val low = k.trim().lowercase(Locale.US)
        if (low in skip) continue
        headers[k.trim()] = v
    }
    if (cookie.isNotEmpty()) headers["Cookie"] = cookie
    if (referer.isNotEmpty()) headers["Referer"] = referer
    val org = resolvePlayerOrigin(referer, origin)
    if (org.isNotEmpty()) headers["Origin"] = org
    return headers
}

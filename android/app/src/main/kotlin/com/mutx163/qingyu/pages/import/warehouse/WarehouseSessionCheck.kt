package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.core.MiniJson
import java.net.URI
import java.net.URISyntaxException
import java.util.UUID

internal const val SESSION_PROBE_TIMEOUT_MS = 12_000L
private const val RETRY_INTERVAL_MS = 20_000L

internal fun warehouseSessionOrigin(url: String): String? {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase() ?: return null
    if (uri.userInfo != null || uri.port > 65535) return null
    val port = when {
        uri.port != -1 -> uri.port
        scheme == "https" -> 443
        else -> 80
    }
    return "$scheme://$host:$port"
}

internal fun parseWarehouseSessionProbeConfig(raw: String, entryUrl: String): WarehouseSessionProbeConfig? {
    val json = MiniJson.tryParse(raw) as? Map<*, *> ?: return null
    if (json["version"] != 1L) return null
    val path = (json["probe_url"] as? String)?.trim() ?: return null
    if (path.startsWith("//")) return null
    val origin = warehouseSessionOrigin(entryUrl) ?: return null
    val target = if (path.startsWith('/')) origin + path else path
    if (warehouseSessionOrigin(target) != origin) return null
    return WarehouseSessionProbeConfig(url = target)
}

internal data class WarehouseSessionProbe(
    val loading: Boolean,
    val config: WarehouseSessionProbeConfig? = null,
    val requestId: String? = null,
    val verdict: WarehouseSessionProbeVerdict = WarehouseSessionProbeVerdict.UNKNOWN,
    val retryAt: Long = 0,
) {
    val pending: Boolean
        get() = loading || sessionProbeMayStillSettle(config, verdict, requestId != null)

    fun invalidate() = WarehouseSessionProbe(loading, config)

    // Same-site navigation keeps settled results, never an outstanding document's callback.
    fun navigating(url: String): WarehouseSessionProbe {
        if (config == null || warehouseSessionOrigin(config.url) != warehouseSessionOrigin(url)) return invalidate()
        return copy(requestId = null)
    }

    fun startIfReady(finishedUrl: String?, now: Long): WarehouseSessionProbe {
        if (finishedUrl == null || config == null) return this
        if (warehouseSessionOrigin(config.url) != warehouseSessionOrigin(finishedUrl)) return invalidate()
        if (requestId != null || now < retryAt) return this
        if (verdict == WarehouseSessionProbeVerdict.ACTIVE || verdict == WarehouseSessionProbeVerdict.INACTIVE) {
            return this
        }
        return copy(
            requestId = UUID.randomUUID().toString(),
            verdict = WarehouseSessionProbeVerdict.UNKNOWN,
            retryAt = now + RETRY_INTERVAL_MS,
        )
    }

    fun timeout(id: String): WarehouseSessionProbe {
        if (requestId != id) return this
        return copy(requestId = null, verdict = WarehouseSessionProbeVerdict.TIMEOUT)
    }

    fun receive(raw: String, pageUrl: String): WarehouseSessionProbe {
        if (requestId == null || config == null) return this
        val message = MiniJson.tryParse(raw) as? Map<*, *> ?: return this
        if (message["requestId"] != requestId) return this
        if (warehouseSessionOrigin(pageUrl) != warehouseSessionOrigin(config.url)) return invalidate()
        val result = when {
            message["timedOut"] == true -> WarehouseSessionProbeVerdict.TIMEOUT
            message["loginForm"] == true -> WarehouseSessionProbeVerdict.INACTIVE
            message["loginForm"] == false && message["timetable"] == true -> WarehouseSessionProbeVerdict.ACTIVE
            else -> WarehouseSessionProbeVerdict.UNKNOWN
        }
        return copy(requestId = null, verdict = result)
    }
}

internal fun warehouseSessionProbeScript(url: String, requestId: String): String = """
    (async () => {
      const target = new URL(${MiniJson.encode(url)});
      const signal = {type: 'sessionProbe', requestId: ${MiniJson.encode(requestId)}};
      const controller = new AbortController();
      const timer = setTimeout(() => {
        signal.timedOut = true;
        controller.abort();
      }, $SESSION_PROBE_TIMEOUT_MS);
      try {
        if (target.origin !== location.origin) return;
        const response = await fetch(target, {
          mode: 'same-origin', credentials: 'same-origin', cache: 'no-store', signal: controller.signal
        });
        if (!response.ok || new URL(response.url).origin !== location.origin) return;
        if (!/^text\/html(?:;|$)/i.test(response.headers.get('content-type'))) return;
        const html = await response.text();
        if (html.length < 400) return;
        const template = document.createElement('template');
        template.innerHTML = html;
        signal.loginForm = !!template.content.querySelector('input[type="password"]');
        signal.timetable = !!template.content.querySelector('#kbtable, .table_border');
      } catch (_) {
        // No response data leaves this document.
      } finally {
        clearTimeout(timer);
        window.QingyuBridge.postMessage(JSON.stringify(signal));
      }
    })();
""".trimIndent()

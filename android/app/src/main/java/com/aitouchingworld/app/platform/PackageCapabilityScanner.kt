package com.aitouchingworld.app.platform

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import com.aitouchingworld.app.domain.AiAssistantHeuristics
import com.aitouchingworld.app.domain.CatalogEntry
import com.aitouchingworld.app.domain.ComponentDeclaration
import com.aitouchingworld.app.domain.McpDeclarationHeuristics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AiAssistantApp(
    val packageName: String,
    val label: String,
    val evidences: List<String>
)

data class McpCandidate(
    val packageName: String,
    val appLabel: String,
    val componentName: String,
    val componentType: String,
    val endpoint: String?,
    val reason: String,
    val callable: Boolean
)

data class CapabilityScanResult(
    val aiAssistants: List<AiAssistantApp> = emptyList(),
    val mcpCandidates: List<McpCandidate> = emptyList(),
    val builtInEntries: List<CatalogEntry> = emptyList(),
    val installedPackageCount: Int = 0,
    val scannedAtMs: Long = 0L
)

class PackageCapabilityScanner(context: Context) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager

    suspend fun scan(): CapabilityScanResult = withContext(Dispatchers.IO) { scanBlocking() }

    private data class ProbeHit(val action: String?, val scheme: String?)

    /**
     * 公开 SDK 不暴露 ComponentInfo.intentFilters，因此用隐式 Intent 探测声明了 mcp scheme/action 的组件，
     * 命中后从 ResolveInfo.filter 读取匹配到的 action 与 scheme，供 McpDeclarationHeuristics 判定。
     */
    private fun probeMcpDeclarations(): Map<String, List<ProbeHit>> {
        val hits = LinkedHashMap<String, MutableList<ProbeHit>>()
        fun record(
            pkg: String?,
            component: String?,
            probeAction: String?,
            probeScheme: String?,
            filter: IntentFilter?
        ) {
            if (pkg.isNullOrBlank() || component.isNullOrBlank()) return
            val actions = ArrayList<String>()
            val schemes = ArrayList<String>()
            if (filter != null) {
                for (i in 0 until filter.countActions()) {
                    filter.getAction(i)?.let { if (it !in actions) actions.add(it) }
                }
                for (i in 0 until filter.countDataSchemes()) {
                    filter.getDataScheme(i)?.let { if (it !in schemes) schemes.add(it) }
                }
            }
            if (actions.isEmpty() && probeAction != null) actions.add(probeAction)
            if (schemes.isEmpty() && probeScheme != null) schemes.add(probeScheme)
            val list = hits.getOrPut("$pkg|$component") { ArrayList() }
            if (actions.isEmpty() && schemes.isEmpty()) {
                list.add(ProbeHit(probeAction, probeScheme))
            } else {
                for (a in actions) {
                    for (s in schemes) {
                        val hit = ProbeHit(a, s)
                        if (hit !in list) list.add(hit)
                    }
                }
            }
        }

        val probes = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("mcp://probe")),
            Intent(Intent.ACTION_VIEW, Uri.parse("mcp://probe/path")),
            Intent("android.intent.action.MCP", Uri.parse("mcp://probe")),
            Intent("mcp", Uri.parse("mcp://probe"))
        )
        for (probe in probes) {
            val probeAction = probe.action
            val probeScheme = probe.data?.scheme
            runCatching {
                pm.queryIntentActivities(probe, 0).forEach { r: ResolveInfo ->
                    val info = r.activityInfo
                    record(
                        info?.packageName ?: r.resolvePackageName,
                        info?.name,
                        probeAction,
                        probeScheme,
                        r.filter
                    )
                }
            }
            runCatching {
                pm.queryIntentServices(probe, 0).forEach { r: ResolveInfo ->
                    val info = r.serviceInfo
                    record(
                        info?.packageName ?: r.resolvePackageName,
                        info?.name,
                        probeAction,
                        probeScheme,
                        r.filter
                    )
                }
            }
            runCatching {
                pm.queryBroadcastReceivers(probe, 0).forEach { r: ResolveInfo ->
                    val info = r.activityInfo
                    record(
                        info?.packageName ?: r.resolvePackageName,
                        info?.name,
                        probeAction,
                        probeScheme,
                        r.filter
                    )
                }
            }
        }
        return hits
    }

    @Suppress("DEPRECATION")
    private fun scanBlocking(): CapabilityScanResult {
        val flags = PackageManager.GET_META_DATA or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        val packages: List<PackageInfo> = runCatching { pm.getInstalledPackages(flags) }.getOrDefault(emptyList())
        val labels = HashMap<String, String>(packages.size)
        for (pkg in packages) {
            val label = runCatching { pkg.applicationInfo?.loadLabel(pm)?.toString()?.trim() }.getOrNull()
            labels[pkg.packageName] = label?.takeIf { it.isNotBlank() } ?: pkg.packageName
        }
        val installed = labels.keys

        val assistantEvidence = LinkedHashMap<String, LinkedHashSet<String>>()
        fun addEvidence(pkg: String, evidence: String) {
            if (pkg.isBlank()) return
            assistantEvidence.getOrPut(pkg) { LinkedHashSet() }.add(evidence)
        }

        for ((pkg, label) in labels) {
            if (AiAssistantHeuristics.knownName(pkg) != null) addEvidence(pkg, "已知助手包名")
            AiAssistantHeuristics.matchNameKeyword(label)?.let { addEvidence(pkg, "名称关键词：$it") }
        }
        runCatching {
            val assist = pm.resolveActivity(Intent(Intent.ACTION_ASSIST), PackageManager.MATCH_DEFAULT_ONLY)
            assist?.activityInfo?.packageName?.let { addEvidence(it, "系统默认助手") }
        }
        runCatching {
            val voiceIntent = Intent("android.service.voice.VoiceInteractionService")
            pm.queryIntentServices(voiceIntent, 0).forEach { resolved ->
                resolved.serviceInfo?.packageName?.let { addEvidence(it, "语音交互服务") }
            }
        }

        val assistants = assistantEvidence
            .filterKeys { it in installed }
            .map { (pkg, evidences) ->
                AiAssistantApp(
                    packageName = pkg,
                    label = labels[pkg] ?: pkg,
                    evidences = evidences.toList()
                )
            }
            .sortedWith(
                compareByDescending<AiAssistantApp> { app -> app.evidences.any { it == "已知助手包名" } }
                    .thenByDescending { app -> app.evidences.any { it == "系统默认助手" } }
                    .thenBy { it.label.lowercase() }
            )

        val probeHits = probeMcpDeclarations()
        val candidates = LinkedHashMap<String, McpCandidate>()
        for (pkg in packages) {
            val packageName = pkg.packageName
            val appLabel = labels[packageName] ?: packageName
            val components = ArrayList<Pair<String, ComponentInfo>>()
            pkg.activities?.let { list -> list.forEach { components.add("activity" to it) } }
            pkg.services?.let { list -> list.forEach { components.add("service" to it) } }
            pkg.receivers?.let { list -> list.forEach { components.add("receiver" to it) } }
            pkg.providers?.let { list -> list.forEach { components.add("provider" to it) } }

            for ((type, info) in components) {
                if (!info.exported) continue
                val componentNameRaw = info.name ?: continue
                val actions = ArrayList<String>()
                val schemes = ArrayList<String>()
                probeHits["$packageName|$componentNameRaw"]?.forEach { hit ->
                    hit.action?.let { if (it !in actions) actions.add(it) }
                    hit.scheme?.let { if (it !in schemes) schemes.add(it) }
                }
                val metadata = HashMap<String, String>()
                info.metaData?.let { bundle ->
                    for (key in bundle.keySet()) {
                        val value = runCatching { bundle.get(key) }.getOrNull()
                        if (value is String) metadata[key] = value
                    }
                }
                val componentName = info.name ?: continue
                val finding = McpDeclarationHeuristics.inspect(
                    ComponentDeclaration(
                        packageName = packageName,
                        componentName = componentName,
                        componentType = type,
                        exported = true,
                        actions = actions,
                        schemes = schemes,
                        metadata = metadata
                    )
                ) ?: continue
                val key = "$packageName|${finding.componentName}"
                candidates.putIfAbsent(
                    key,
                    McpCandidate(
                        packageName = packageName,
                        appLabel = appLabel,
                        componentName = finding.componentName,
                        componentType = finding.componentType,
                        endpoint = finding.endpoint,
                        reason = finding.reason,
                        callable = finding.callable
                    )
                )
            }
        }

        return CapabilityScanResult(
            aiAssistants = assistants,
            mcpCandidates = candidates.values.sortedWith(
                compareByDescending<McpCandidate> { it.callable }
                    .thenBy { it.appLabel.lowercase() }
                    .thenBy { it.componentName }
            ),
            builtInEntries = BuiltInActionRegistry.toCatalogEntries(installed),
            installedPackageCount = packages.size,
            scannedAtMs = System.currentTimeMillis()
        )
    }
}

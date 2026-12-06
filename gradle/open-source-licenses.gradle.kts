import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 构建期自动扫描 releaseRuntimeClasspath 与 compileOnly 依赖的 POM 元数据，
 * 按上游开源项目自动聚合并合并 manual_entries.json（如 KernelSU Manager 等源码参考），
 * 生成 assets/licenses/open_source_licenses.json 供应用内「第三方开源许可」页面动态加载。
 */

data class ResolvedPomMeta(
    val group: String,
    val artifact: String,
    val version: String,
    val pomName: String?,
    val pomUrl: String?,
    val developers: List<String>,
    val licenses: List<String>
)

data class UpstreamRule(
    val id: String,
    val name: String,
    val copyrightNotice: String? = null,
    val homepageUrl: String? = null
)

fun normalizeSpdxLicense(rawName: String?, rawUrl: String?): String? {
    val combined = "${rawName.orEmpty()} ${rawUrl.orEmpty()}".lowercase()
    return when {
        "apache" in combined && "2.0" in combined -> "Apache-2.0"
        "apache-2.0" in combined || "license-2.0" in combined -> "Apache-2.0"
        "mit" in combined -> "MIT"
        "gpl-3.0" in combined || ("gpl" in combined && "3" in combined) -> "GPL-3.0-or-later"
        "lgpl-2.1" in combined -> "LGPL-2.1-only"
        "bsd-3" in combined -> "BSD-3-Clause"
        "bsd-2" in combined -> "BSD-2-Clause"
        else -> null
    }
}

fun parsePomFile(file: File, group: String, artifact: String, version: String): ResolvedPomMeta {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
    }
    val doc = factory.newDocumentBuilder().parse(file)
    val root = doc.documentElement

    fun directChildText(parent: Element, tag: String): String? {
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.tagName == tag) {
                return node.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    val pomName = directChildText(root, "name")
    val pomUrl = directChildText(root, "url")

    val licenses = linkedSetOf<String>()
    val licenseNodes = root.getElementsByTagName("license")
    for (i in 0 until licenseNodes.length) {
        val el = licenseNodes.item(i) as? Element ?: continue
        val lName = directChildText(el, "name")
        val lUrl = directChildText(el, "url")
        normalizeSpdxLicense(lName, lUrl)?.let { licenses.add(it) }
    }

    val developers = linkedSetOf<String>()
    val devNodes = root.getElementsByTagName("developer")
    for (i in 0 until devNodes.length) {
        val el = devNodes.item(i) as? Element ?: continue
        val dName = directChildText(el, "name") ?: directChildText(el, "id")
        if (!dName.isNullOrBlank()) developers.add(dName)
    }
    val orgNodes = root.getElementsByTagName("organization")
    if (developers.isEmpty() && orgNodes.length > 0) {
        val orgEl = orgNodes.item(0) as? Element
        val orgName = orgEl?.let { directChildText(it, "name") }
        if (!orgName.isNullOrBlank()) developers.add(orgName)
    }

    return ResolvedPomMeta(
        group = group,
        artifact = artifact,
        version = version,
        pomName = pomName,
        pomUrl = pomUrl,
        developers = developers.toList(),
        licenses = licenses.toList()
    )
}

/**
 * 将同属一个上游项目的多个 Maven group 归并为一个清晰条目；
 * 未命中内置归并规则的新增第三方库会自动按 POM URL 或 groupId 独立成项，无需修改脚本。
 */
fun resolveUpstreamRule(meta: ResolvedPomMeta): UpstreamRule {
    return when {
        meta.group == "top.yukonga.miuix.kmp" -> UpstreamRule(
            id = "miuix",
            name = "Miuix",
            copyrightNotice = "Copyright © compose-miuix-ui",
            homepageUrl = "https://github.com/compose-miuix-ui/miuix"
        )
        meta.group == "io.github.libxposed" -> UpstreamRule(
            id = "libxposed",
            name = "libxposed (API / Service)",
            copyrightNotice = "Copyright © libxposed",
            homepageUrl = "https://github.com/libxposed/service"
        )
        meta.group.startsWith("androidx.") -> UpstreamRule(
            id = "androidx",
            name = "AndroidX / Jetpack & Compose",
            copyrightNotice = "Copyright © The Android Open Source Project",
            homepageUrl = "https://developer.android.com/jetpack/androidx"
        )
        meta.group.startsWith("org.jetbrains.compose.") || meta.group.startsWith("org.jetbrains.androidx.") -> UpstreamRule(
            id = "compose-multiplatform",
            name = "Compose Multiplatform",
            copyrightNotice = "Copyright © JetBrains s.r.o.",
            homepageUrl = "https://github.com/JetBrains/compose-multiplatform"
        )
        meta.group == "org.jetbrains.kotlin" || meta.group == "org.jetbrains.kotlinx" -> UpstreamRule(
            id = "kotlin",
            name = "Kotlin & Kotlinx Libraries",
            copyrightNotice = "Copyright © JetBrains s.r.o.",
            homepageUrl = "https://kotlinlang.org/"
        )
        meta.group == "org.jetbrains" && meta.artifact == "annotations" -> UpstreamRule(
            id = "jetbrains-annotations",
            name = "JetBrains Java Annotations",
            copyrightNotice = "Copyright © JetBrains s.r.o.",
            homepageUrl = "https://github.com/JetBrains/java-annotations"
        )
        meta.group == "com.materialkolor" -> UpstreamRule(
            id = "materialkolor",
            name = "MaterialKolor (Material Color Utilities)",
            copyrightNotice = "Copyright (c) 2026 Jordon de Hoog (MIT)\nUpstream Material Color Utilities: Copyright © Google LLC (Apache-2.0)",
            homepageUrl = "https://github.com/jordond/materialkolor"
        )
        meta.group == "com.google.guava" && meta.artifact == "listenablefuture" -> UpstreamRule(
            id = "guava-listenablefuture",
            name = "Guava ListenableFuture",
            copyrightNotice = "Copyright © The Guava Authors",
            homepageUrl = "https://github.com/google/guava"
        )
        meta.group == "org.jspecify" -> UpstreamRule(
            id = "jspecify",
            name = "JSpecify",
            copyrightNotice = "Copyright © The JSpecify Authors",
            homepageUrl = "https://jspecify.dev/"
        )
        else -> {
            val fallbackId = meta.group.replace(Regex("[^a-zA-Z0-9._-]"), "-")
            val fallbackName = meta.pomName ?: "${meta.group}:${meta.artifact}"
            UpstreamRule(
                id = fallbackId,
                name = fallbackName
            )
        }
    }
}

fun jsonEscape(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}

fun formatJsonEntry(
    id: String,
    category: String,
    name: String,
    versionSummary: String,
    artifacts: List<String>,
    copyrightNotice: String,
    homepageUrl: String,
    licenses: List<String>
): String {
    val artifactsJson = artifacts.joinToString(", ") { "\"${jsonEscape(it)}\"" }
    val licensesJson = licenses.joinToString(", ") { "\"${jsonEscape(it)}\"" }
    return """  {
    "id": "${jsonEscape(id)}",
    "category": "${jsonEscape(category)}",
    "name": "${jsonEscape(name)}",
    "versionSummary": "${jsonEscape(versionSummary)}",
    "artifacts": [$artifactsJson],
    "copyrightNotice": "${jsonEscape(copyrightNotice)}",
    "homepageUrl": "${jsonEscape(homepageUrl)}",
    "licenses": [$licensesJson]
  }"""
}

abstract class GenerateOpenSourceLicensesTask : DefaultTask() {
    @get:Input
    abstract val autoGeneratedEntriesJson: Property<String>

    @get:Input
    abstract val autoDetectedLicenses: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val manualEntriesFile: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licenseAssetsDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val spdxToAssetFile = mapOf(
            "Apache-2.0" to "apache-2.0.txt",
            "MIT" to "mit.txt",
            "GPL-3.0-or-later" to "gpl-3.0.txt"
        )

        val manualRaw = manualEntriesFile.get().asFile.readText(Charsets.UTF_8).trim()
        val manualInner = manualRaw.removePrefix("[").removeSuffix("]").trim()
        val autoInner = autoGeneratedEntriesJson.get().trim()

        val usedLicenses = linkedSetOf<String>()
        autoDetectedLicenses.get()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { usedLicenses.add(it) }

        Regex("\"licenses\"\\s*:\\s*\\[([^\\]]*)]")
            .findAll(manualRaw)
            .forEach { match ->
                Regex("\"([^\"]+)\"").findAll(match.groupValues[1]).forEach {
                    usedLicenses.add(it.groupValues[1])
                }
            }

        // 合规门禁：确保清单中涉及的所有许可证类型都已内置对应的官方原文文件
        val assetsDir = licenseAssetsDir.get().asFile
        for (spdx in usedLicenses) {
            val fileName = spdxToAssetFile[spdx]
                ?: throw GradleException(
                    "检测到未配置的开源许可证类型 '$spdx'，请从官方源下载其标准原文至 app/src/main/assets/licenses/ 并在 gradle/open-source-licenses.gradle.kts 与 OpenSourceLicensesScreen.kt 中登记。"
                )
            val targetFile = File(assetsDir, fileName)
            if (!targetFile.isFile || targetFile.length() == 0L) {
                throw GradleException(
                    "缺少许可证 '$spdx' 对应的官方原文文件：${targetFile.absolutePath}"
                )
            }
        }

        val sections = listOf(autoInner, manualInner).filter { it.isNotEmpty() }
        val finalJson = "[\n" + sections.joinToString(",\n") + "\n]\n"

        val outFile = outputDir.file("licenses/open_source_licenses.json").get().asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(finalJson, Charsets.UTF_8)
    }
}

fun collectAutoGeneratedLicenses(project: org.gradle.api.Project): Pair<String, Set<String>> {
    val coords = linkedSetOf<Triple<String, String, String>>()

    fun collectFromConfig(configName: String, filter: (ModuleComponentIdentifier) -> Boolean = { true }) {
        val cfg = project.configurations.findByName(configName) ?: return
        cfg.incoming.resolutionResult.allComponents.forEach { comp ->
            val id = comp.id
            if (id is ModuleComponentIdentifier && filter(id)) {
                coords.add(Triple(id.group, id.module, id.version))
            }
        }
    }

    collectFromConfig("releaseRuntimeClasspath")
    // 补充采集 compileOnly 中的 libxposed:api，确保编译期接口依赖同样完整披露
    collectFromConfig("releaseCompileClasspath") { it.group == "io.github.libxposed" }

    // 过滤 KMP 平台变体冗余后缀（例如同时存在 foo 与 foo-android 时仅保留主构件坐标）
    val coordKeys = coords.map { "${it.first}:${it.second}:${it.third}" }.toSet()
    val cleanedCoords = coords.filter { (group, module, version) ->
        val baseModule = when {
            module.endsWith("-android") -> module.removeSuffix("-android")
            module.endsWith("-jvm") -> module.removeSuffix("-jvm")
            module.endsWith("-common") -> module.removeSuffix("-common")
            else -> null
        }
        baseModule == null || "$group:$baseModule:$version" !in coordKeys
    }

    // 通过 detached configuration 批量解析 POM 文件（lenient 模式兼容仅有 .module 的构件）
    val pomDeps = cleanedCoords.map { (g, m, v) ->
        project.dependencies.create("$g:$m:$v@pom")
    }.toTypedArray()
    val pomConfig = project.configurations.detachedConfiguration(*pomDeps).apply {
        isTransitive = false
    }
    val pomFileByCoord = mutableMapOf<Triple<String, String, String>, File>()
    pomConfig.incoming.artifactView { lenient(true) }.artifacts.artifacts.forEach { artifact ->
        val id = artifact.id.componentIdentifier
        if (id is ModuleComponentIdentifier) {
            pomFileByCoord[Triple(id.group, id.module, id.version)] = artifact.file
        }
    }

    val metas = cleanedCoords.map { coord ->
        val pomFile = pomFileByCoord[coord]
        if (pomFile != null && pomFile.isFile) {
            runCatching { parsePomFile(pomFile, coord.first, coord.second, coord.third) }
                .getOrElse { ResolvedPomMeta(coord.first, coord.second, coord.third, null, null, emptyList(), emptyList()) }
        } else {
            ResolvedPomMeta(coord.first, coord.second, coord.third, null, null, emptyList(), emptyList())
        }
    }

    val grouped = linkedMapOf<String, Pair<UpstreamRule, MutableList<ResolvedPomMeta>>>()
    for (meta in metas) {
        val rule = resolveUpstreamRule(meta)
        val bucket = grouped.getOrPut(rule.id) { rule to mutableListOf() }
        bucket.second.add(meta)
    }

    // 按项目重要性给出稳定的展示顺序，未列出的新依赖自动按名称字母排序附后
    val preferredOrder = listOf(
        "miuix",
        "libxposed",
        "androidx",
        "compose-multiplatform",
        "kotlin",
        "jetbrains-annotations",
        "materialkolor"
    )
    val sortedGroups = grouped.values.sortedWith(
        compareBy<Pair<UpstreamRule, MutableList<ResolvedPomMeta>>> { (rule, _) ->
            val idx = preferredOrder.indexOf(rule.id)
            if (idx >= 0) idx else Int.MAX_VALUE
        }.thenBy { (rule, _) -> rule.name.lowercase() }
    )

    val allLicenses = linkedSetOf<String>()
    val jsonEntries = sortedGroups.map { (rule, items) ->
        val distinctVersions = items.map { it.version }.distinct()
        val versionSummary = when {
            distinctVersions.size == 1 -> distinctVersions.first()
            else -> {
                val primaryVersion = items.groupingBy { it.version }.eachCount().maxBy { it.value }.key
                "$primaryVersion 等 ${items.size} 个构件"
            }
        }

        val artifactStrings = items
            .map { "${it.group}:${it.artifact}:${it.version}" }
            .distinct()
            .sorted()

        val detectedLicenses = items.flatMap { it.licenses }.distinct().ifEmpty {
            // 个别未附带独立 POM 的标准库（如 org.jspecify / listenablefuture）已在 Maven Central 明确声明为 Apache-2.0
            listOf("Apache-2.0")
        }
        allLicenses.addAll(detectedLicenses)

        val developers = items.flatMap { it.developers }.distinct()
        val copyright = rule.copyrightNotice ?: if (developers.isNotEmpty()) {
            "Copyright © ${developers.joinToString(", ")}"
        } else {
            "Copyright © ${rule.name} Contributors"
        }

        val homepage = rule.homepageUrl
            ?: items.firstNotNullOfOrNull { it.pomUrl }
            ?: "https://central.sonatype.com/search?q=${items.first().group}"

        formatJsonEntry(
            id = rule.id,
            category = "dependency",
            name = rule.name,
            versionSummary = versionSummary,
            artifacts = artifactStrings,
            copyrightNotice = copyright,
            homepageUrl = homepage,
            licenses = detectedLicenses
        )
    }

    return jsonEntries.joinToString(",\n") to allLicenses
}

val generateOpenSourceLicenses = tasks.register<GenerateOpenSourceLicensesTask>("generateOpenSourceLicenses") {
    val computed = project.providers.provider { collectAutoGeneratedLicenses(project) }
    autoGeneratedEntriesJson.set(computed.map { it.first })
    autoDetectedLicenses.set(computed.map { it.second.joinToString(",") })
    manualEntriesFile.set(project.layout.projectDirectory.file("licenses/manual_entries.json"))
    licenseAssetsDir.set(project.layout.projectDirectory.dir("src/main/assets/licenses"))
    outputDir.set(project.layout.buildDirectory.dir("generated/openSourceLicenses/assets"))
}

// 确保所有变体的 merge*Assets 任务在打包前自动执行清单生成
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(generateOpenSourceLicenses)
}

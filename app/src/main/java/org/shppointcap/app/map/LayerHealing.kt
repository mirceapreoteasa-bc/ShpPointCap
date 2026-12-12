package org.shppointcap.app.map

import org.gcap.core.ShpFormat

/**
 * Pure, JVM-testable problem-layer scanner. Mirrors [LayerVerification] in
 * style: no Android/IO dependencies. Detection only — never invents data,
 * never rebuilds .shx/.dbf, never relabels a CRS, never deletes files.
 */
object LayerHealing {

    /**
     * WRITE_CPG writes only the .cpg; WRITE_PRJ_ASSUMED writes only the .prj, and only the UTM zone the app
     * already assumes for a layer without one ([Utm.ASSUMED_ZONE]), so the file says how it is drawn.
     * Neither ever replaces a file that is there.
     */
    enum class FixKind { WRITE_CPG, WRITE_PRJ_ASSUMED, DEDUPE_ROWS, NORMALIZE_STEM_CASE }

    data class Issue(
        val code: String,
        val message: String,
        val fixable: Boolean = false,
        val fix: FixKind? = null,
        val target: String? = null,
    )

    data class LayerHealth(val name: String, val issues: List<Issue>)

    data class FileSet(
        val shpName: String,
        val presentSidecars: Set<String> = emptySet(), // lowercased exts
        val headerBytes: ByteArray? = null,
        val prjText: String? = null,
    )

    data class Report(val layers: List<LayerHealth>, val projectIssues: List<Issue>)

    private val REQUIRED_SIDECARS = setOf("shx", "dbf", "prj", "cpg")

    fun stemOf(name: String): String = LayerImport.stemOf(name)

    /**
     * The one file a sidecar fix creates — (name, bytes) — or null when there is nothing to write:
     * not a sidecar fix, or a file with that extension is already there for this layer (any case).
     * The fix only ever creates a missing file; it never replaces one.
     */
    fun sidecarToWrite(issue: Issue, folderNames: List<String>): Pair<String, ByteArray>? {
        val stem = issue.target ?: return null
        val (ext, text) = when (issue.fix) {
            FixKind.WRITE_CPG -> "cpg" to org.gcap.core.ShpAuxiliaryExporter.CPG_CONTENT
            FixKind.WRITE_PRJ_ASSUMED -> "prj" to org.gcap.core.ShpAuxiliaryExporter.PRJ_CONTENT
            else -> return null
        }
        val there = folderNames.any { LayerImport.stemOf(it).equals(stem, true) && it.endsWith(".$ext", true) }
        if (there) return null
        return "$stem.$ext" to text.toByteArray(Charsets.US_ASCII)
    }

    fun scan(files: List<FileSet>, projectText: String?): Report {
        val layers = files.map { f ->
            val issues = mutableListOf<Issue>()
            val stem = stemOf(f.shpName)
            // Mixed-case stem (report + fixable).
            if (stem != stem.lowercase()) {
                issues += Issue(
                    code = "stem-mixed-case",
                    message = "Mixed-case stem '$stem' should be lowercased.",
                    fixable = true,
                    fix = FixKind.NORMALIZE_STEM_CASE,
                    target = stem,
                )
            }
            // Missing sidecars.
            val present = f.presentSidecars.map { it.lowercase() }.toSet()
            for (ext in listOf("shx", "dbf", "prj", "cpg")) {
                if (ext !in present) {
                    val fix = when (ext) {
                        "cpg" -> FixKind.WRITE_CPG
                        "prj" -> FixKind.WRITE_PRJ_ASSUMED
                        else -> null
                    }
                    issues += Issue(
                        code = "sidecar-missing-$ext",
                        message = if (ext == "prj")
                            "Missing .prj sidecar: drawn as UTM Zone ${Utm.ASSUMED_ZONE}N (NAD83)."
                        else "Missing .$ext sidecar.",
                        fixable = fix != null,
                        fix = fix,
                        target = stem,
                    )
                }
            }
            // Unreadable header.
            val info = f.headerBytes?.let { ShpFormat.shpHeader(it) }
            val unreadable = f.headerBytes == null ||
                f.headerBytes.size < 100 ||
                info == null
            if (unreadable) {
                issues += Issue(
                    code = "unreadable",
                    message = "Unreadable or truncated .shp header.",
                    fixable = false,
                )
            }
            // Unrecognized CRS.
            val crs = Utm.classify(f.prjText)
            if (crs.kind == Utm.Crs.OTHER) {
                issues += Issue(
                    code = "crs-unknown",
                    message = "Unrecognized CRS.",
                    fixable = false,
                )
            }
            // MULTIPOINT.
            if (info?.shapeType == ShpFormat.TYPE_MULTIPOINT ||
                info?.shapeType == ShpFormat.TYPE_MULTIPOINTZ
            ) {
                issues += Issue(
                    code = "multipoint-unsupported",
                    message = "MULTIPOINT shape type is not supported.",
                    fixable = false,
                )
            }
            LayerHealth(name = f.shpName, issues = issues)
        }

        // Project-level duplicate spec rows.
        val projectIssues = mutableListOf<Issue>()
        val specs = try {
            if (projectText.isNullOrBlank()) emptyList()
            else LayerStyle.parseProject(projectText)
        } catch (e: Exception) {
            emptyList()
        }
        val groups = linkedMapOf<String, MutableList<String>>()
        for (s in specs) {
            if (s.name.isBlank()) continue
            groups.getOrPut(s.name.trim().lowercase()) { mutableListOf() }.add(s.name)
        }
        for ((key, names) in groups) {
            if (names.size > 1) {
                projectIssues += Issue(
                    code = "duplicate-spec-row",
                    message = "Duplicate spec rows for '$key'.",
                    fixable = true,
                    fix = FixKind.DEDUPE_ROWS,
                    target = names.first(),
                )
            }
        }

        return Report(layers = layers, projectIssues = projectIssues)
    }
}

import java.nio.file.Files

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.aboutlibraries) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.register("validateFdroidMetadata") {
    group = "verification"
    description = "Checks F-Droid text limits for all languages and changelog versions."

    // fdroidserver/common.py: char_limits; update.py: _set_localized_text_entry.
    val limits = mapOf(
        "title.txt" to 50, "name.txt" to 50,
        "short_description.txt" to 80, "summary.txt" to 80,
        "full_description.txt" to 4000, "description.txt" to 4000,
        "video.txt" to 256,
    )
    val singleLineFields = limits.keys - setOf("full_description.txt", "description.txt")
    val metadataDirectory = layout.projectDirectory.dir("fastlane/metadata/android")
    val metadataFiles = fileTree(metadataDirectory) {
        limits.keys.forEach { include("*/$it") }
        include("*/changelogs/*.txt")
    }
    inputs.files(metadataFiles)

    doLast {
        val files = metadataFiles.files.sortedBy { it.path }
        if (files.isEmpty()) {
            throw GradleException("No F-Droid text metadata found in $metadataDirectory.")
        }
        val errors = files.mapNotNull { file ->
            val path = "fastlane/metadata/android/${file.relativeTo(metadataDirectory.asFile).invariantSeparatorsPath}"
            val limit = if (file.parentFile.name == "changelogs") 500 else limits.getValue(file.name)
            val text = try {
                // Match Python's universal newlines and reject malformed UTF-8.
                Files.readString(file.toPath(), Charsets.UTF_8)
                    .replace("\r\n", "\n").replace('\r', '\n')
            } catch (error: java.io.IOException) {
                return@mapNotNull "$path: Cannot read UTF-8 metadata: ${error.message}"
            }
            // F-Droid trims newlines only for single-line fields. Markup and
            // whitespace in descriptions and changelogs count towards the limit.
            val value = if (file.name in singleLineFields) text.trim('\n') else text
            val length = value.codePointCount(0, value.length)
            if (length > limit) "$path: $length characters; maximum $limit (over by ${length - limit})." else null
        }
        if (errors.isNotEmpty()) {
            throw GradleException(errors.joinToString("\n", "F-Droid metadata validation failed:\n"))
        }
        logger.lifecycle("Checked ${files.size} F-Droid text files: all within their character limits.")
    }
}

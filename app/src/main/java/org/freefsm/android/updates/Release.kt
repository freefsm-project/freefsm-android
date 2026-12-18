package org.freefsm.android.updates

internal sealed interface CheckResult
internal object Current : CheckResult
internal object Unavailable : CheckResult
internal data class Available(val tag: String, val notes: String) : CheckResult {
    val version = tag.removePrefix("v")
    val page = "https://github.com/freefsm-project/freefsm-android/releases/tag/$tag"
}

private val versionPattern = Regex("""v?(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})""")

internal fun stableRelease(
    installed: String, tag: String, draft: Boolean, prerelease: Boolean, notes: String
): CheckResult {
    if (draft || prerelease) return Unavailable
    val local = versionPattern.matchEntire(installed)?.groupValues ?: return Unavailable
    val remote = versionPattern.matchEntire(tag)?.groupValues ?: return Unavailable
    for (part in 1..3) {
        val difference = remote[part].toInt() - local[part].toInt()
        if (difference > 0) return Available(tag, notes)
        if (difference < 0) return Current
    }
    return Current
}

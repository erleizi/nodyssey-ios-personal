package io.github.plaza.core

/** Optional provenance of a personal IPA, independent of its upstream update/version identifiers. */
@ConsistentCopyVisibility
data class PersonalBuildId private constructor(val run: String, val revision: String) {
    companion object {
        /** Non-personal releases, unresolved Xcode placeholders and inconsistent metadata remain unlabelled. */
        fun fromBundle(run: String?, sha: String?): PersonalBuildId? {
            if (run == null || run.length !in 1..10 || run.first() == '0' || !run.all { it in '0'..'9' }) return null
            if (sha == null || sha.length != 40 || !sha.all { it in '0'..'9' || it in 'a'..'f' }) return null
            return PersonalBuildId(run, sha.take(7))
        }
    }
}

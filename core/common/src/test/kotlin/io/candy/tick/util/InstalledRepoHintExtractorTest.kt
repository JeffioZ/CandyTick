package io.candy.tick.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledRepoHintExtractorTest {

    @Test
    fun `extractFromMetaData extracts GitHub repo URL and normalizes git suffix and subpaths`() {
        val hint = InstalledRepoHintExtractor.extractFromMetaData(
            mapOf(
                "android.vivo_nightmode_support" to "false",
                "io.candy.tick.source" to "https://github.com/JeffioZ/CandyTick.git",
            ),
        )
        assertEquals(
            ExtractedRepoHint("JeffioZ", "CandyTick", RepoHintSource.MANIFEST),
            hint,
        )

        val subpath = InstalledRepoHintExtractor.extractFromMetaData(
            mapOf("app.homepage" to "https://github.com/gedoor/legado/releases/latest"),
        )
        assertEquals(
            ExtractedRepoHint("gedoor", "legado", RepoHintSource.MANIFEST),
            subpath,
        )
    }

    @Test
    fun `extractFromMetaData ignores known SDK meta-data keys and library owners`() {
        val hint = InstalledRepoHintExtractor.extractFromMetaData(
            mapOf(
                "com.google.android.gms.source" to "https://github.com/google/guava",
                "androidx.profileinstaller.repo" to "https://github.com/androidx/androidx",
                "app.source" to "https://github.com/square/okhttp",
            ),
        )
        assertNull(hint)
    }

    @Test
    fun `extractFromPackageName parses io_github and com_github packages and strips build suffixes`() {
        assertEquals(
            ExtractedRepoHint("aistra0528", "hail", RepoHintSource.PACKAGE_NAME),
            InstalledRepoHintExtractor.extractFromPackageName("io.github.aistra0528.hail"),
        )
        assertEquals(
            ExtractedRepoHint("lamjoel", "my_app", RepoHintSource.PACKAGE_NAME),
            InstalledRepoHintExtractor.extractFromPackageName("com.github.lamjoel.my_app.debug"),
        )
        assertEquals(
            ExtractedRepoHint("metacubex", "clash.meta", RepoHintSource.PACKAGE_NAME),
            InstalledRepoHintExtractor.extractFromPackageName("com.github.metacubex.clash.meta.foss"),
        )
        assertEquals(
            ExtractedRepoHint("zly2006", "zhplus", RepoHintSource.PACKAGE_NAME),
            InstalledRepoHintExtractor.extractFromPackageName("io.github.zly2006.zhplus.lite"),
        )
        assertNull(InstalledRepoHintExtractor.extractFromPackageName("com.example.demo"))
        assertNull(InstalledRepoHintExtractor.extractFromPackageName("io.github.onlyowner"))
    }

    @Test
    fun `extractBest prefers manifest declaration over package name heuristic`() {
        val hint = InstalledRepoHintExtractor.extractBest(
            packageName = "io.github.oldowner.oldrepo",
            metaData = mapOf("source_url" to "https://github.com/NewOwner/RealRepo"),
        )
        assertEquals(
            ExtractedRepoHint("NewOwner", "RealRepo", RepoHintSource.MANIFEST),
            hint,
        )
    }
}

package eu.kanade.tachiyomi.ui.browse.extension

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

class ExtensionUiModelTest {

    @Test
    fun `item key ignores transient install state`() {
        val extension = availableExtension()

        val idle = ExtensionUiModel.Item(extension, InstallStep.Idle)
        val installing = ExtensionUiModel.Item(extension, InstallStep.Installing)

        idle.key shouldBe installing.key
        listOf(idle, installing).distinctBy { it.key }.size shouldBe 1
    }

    @Test
    fun `item key distinguishes package signatures`() {
        val first = ExtensionUiModel.Item(availableExtension("signature-a"), InstallStep.Idle)
        val second = ExtensionUiModel.Item(availableExtension("signature-b"), InstallStep.Idle)

        first.key shouldNotBe second.key
    }

    private fun availableExtension(signatureHash: String = "signature") = Extension.Available(
        name = "Test extension",
        pkgName = "eu.kanade.tachiyomi.extension.all.test",
        versionName = "1.0.0",
        versionCode = 1L,
        libVersion = 1.0,
        lang = "all",
        isNsfw = false,
        signatureHash = signatureHash,
        storeName = "Test store",
        sources = emptyList(),
        apkUrl = "https://example.com/test.apk",
        iconUrl = "https://example.com/test.png",
    )
}

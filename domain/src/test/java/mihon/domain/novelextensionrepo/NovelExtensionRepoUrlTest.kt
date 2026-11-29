package mihon.domain.novelextensionrepo

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class NovelExtensionRepoUrlTest {

    private val lnReaderIndex =
        "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"

    @Test
    fun `keeps direct repository index URLs`() {
        normalizeNovelExtensionRepoUrl(lnReaderIndex) shouldBe lnReaderIndex
    }

    @Test
    fun `keeps normal directory index URLs`() {
        normalizeNovelExtensionRepoUrl("https://example.com/repo/index.min.json") shouldBe
            "https://example.com/repo/index.min.json"
    }

    @Test
    fun `removes an index suffix appended to a JSON index`() {
        normalizeNovelExtensionRepoUrl("$lnReaderIndex/index.min.json") shouldBe lnReaderIndex
    }

    @Test
    fun `removes repeated app-generated index suffixes`() {
        normalizeNovelExtensionRepoUrl("$lnReaderIndex/index.min.json/index.min.json") shouldBe lnReaderIndex
    }

    @Test
    fun `trims whitespace and trailing slashes`() {
        normalizeNovelExtensionRepoUrl("  https://example.com/repo/  ") shouldBe "https://example.com/repo"
    }
}

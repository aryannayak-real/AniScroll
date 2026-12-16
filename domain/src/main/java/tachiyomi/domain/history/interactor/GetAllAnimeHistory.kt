package tachiyomi.domain.history.interactor

import tachiyomi.domain.history.model.AnimeHistory
import tachiyomi.domain.history.repository.AnimeHistoryRepository

class GetAllAnimeHistory(
    private val repository: AnimeHistoryRepository,
) {

    suspend fun await(): List<AnimeHistory> {
        return repository.getAllHistory()
    }
}

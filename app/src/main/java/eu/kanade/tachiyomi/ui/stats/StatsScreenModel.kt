package eu.kanade.tachiyomi.ui.stats

import android.app.Application
import androidx.compose.ui.util.fastDistinctBy
import androidx.compose.ui.util.fastFilter
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import chimahon.anki.AnkiProfile
import chimahon.novel.data.Statistics
import chimahon.novel.interactor.GetLibraryNovels
import chimahon.novel.interactor.GetReadNovelNotInLibraryView
import eu.kanade.core.util.fastCountNot
import eu.kanade.presentation.more.stats.StatsDateScale
import eu.kanade.presentation.more.stats.StatsScreenState
import eu.kanade.presentation.more.stats.data.StatsData
import eu.kanade.presentation.more.stats.data.StatsType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.dictionary.DictionaryPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import tachiyomi.domain.entries.anime.interactor.GetLibraryAnime
import tachiyomi.domain.entries.anime.interactor.GetSeenAnimeNotInLibraryView
import tachiyomi.domain.history.interactor.GetAllAnimeHistory
import tachiyomi.domain.history.interactor.GetAllHistory
import tachiyomi.domain.history.interactor.GetTotalReadDuration
import tachiyomi.domain.history.interactor.GetTotalWatchDuration
import tachiyomi.domain.history.model.AnimeHistory
import tachiyomi.domain.history.model.History
import tachiyomi.domain.history.model.ReadingSession
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.library.model.LibraryAnime
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetReadMangaNotInLibraryView
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

class StatsScreenModel(
    val titleId: String? = null,
    val isNovel: Boolean = false,
    val isAnime: Boolean = false,
    val titleName: String? = null,
    private val downloadManager: DownloadManager = Injekt.get(),
    private val getLibraryManga: GetLibraryManga = Injekt.get(),
    private val getLibraryAnime: GetLibraryAnime = Injekt.get(),
    private val getSeenAnimeNotInLibraryView: GetSeenAnimeNotInLibraryView = Injekt.get(),
    private val getAllAnimeHistory: GetAllAnimeHistory = Injekt.get(),
    private val getTotalWatchDuration: GetTotalWatchDuration = Injekt.get(),
    private val getTotalReadDuration: GetTotalReadDuration = Injekt.get(),
    private val getAllHistory: GetAllHistory = Injekt.get(),
    private val historyRepository: HistoryRepository = Injekt.get(),
    private val getTracks: GetTracks = Injekt.get(),
    private val preferences: LibraryPreferences = Injekt.get(),
    private val trackerManager: TrackerManager = Injekt.get(),
    private val getReadMangaNotInLibraryView: GetReadMangaNotInLibraryView = Injekt.get(),
    private val context: Application = Injekt.get(),
    private val dictionaryPreferences: DictionaryPreferences = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val novelRepository: tachiyomi.domain.novel.repository.NovelRepository = Injekt.get(),
    private val novelReadingStatsRepository: tachiyomi.domain.novel.repository.NovelReadingStatsRepository = Injekt.get(),
    private val getLibraryNovels: GetLibraryNovels = Injekt.get(),
    private val getReadNovelNotInLibraryView: GetReadNovelNotInLibraryView = Injekt.get(),
) : StateScreenModel<StatsScreenState>(StatsScreenState.Loading) {

    private val loggedInTrackers by lazy { trackerManager.loggedInTrackers() }

    private val _allRead = MutableStateFlow(true)
    val allRead = _allRead.asStateFlow()

    private val _dateScale = MutableStateFlow(StatsDateScale.Day)
    val dateScale = _dateScale.asStateFlow()

    private val _dateOffset = MutableStateFlow(0)
    val dateOffset = _dateOffset.asStateFlow()

    private val _statsType = MutableStateFlow(StatsType.All)
    val statsType = _statsType.asStateFlow()

    private val _activeProfileId = MutableStateFlow<String?>(null)
    val activeProfileId = _activeProfileId.asStateFlow()

    private val _profiles = MutableStateFlow<List<AnkiProfile>>(emptyList())
    val profiles = _profiles.asStateFlow()

    fun setProfileFilter(profileId: String?) {
        _activeProfileId.value = profileId
    }

    private data class CombinedFilters(
        val allRead: Boolean,
        val dateScale: StatsDateScale,
        val dateOffset: Int,
        val statsType: StatsType,
        val activeProfileId: String?,
    )

    init {
        val combinedFlow = combine(
            _allRead,
            _dateScale,
            _dateOffset,
            _statsType,
            _activeProfileId,
        ) { allRead, dateScale, dateOffset, statsType, activeProfileId ->
            CombinedFilters(allRead, dateScale, dateOffset, statsType, activeProfileId)
        }

        combine(
            combinedFlow,
            dictionaryPreferences.rawProfiles().changes(),
        ) { tuple, rawProfilesJson ->
            val allRead = tuple.allRead
            val dateScale = tuple.dateScale
            val dateOffset = tuple.dateOffset
            val statsType = tuple.statsType
            val activeProfileId = tuple.activeProfileId

            val libraryManga = if (titleId != null) {
                if (!isNovel && !isAnime) {
                    val lm = getLibraryManga.await().find { it.id.toString() == titleId }
                        ?: getReadMangaNotInLibraryView.await().find { it.id.toString() == titleId }
                    if (lm != null) listOf(lm) else emptyList()
                } else {
                    emptyList()
                }
            } else {
                getLibraryManga.await() + if (allRead) {
                    getReadMangaNotInLibraryView.await()
                } else {
                    emptyList()
                }
            }

            val distinctLibraryManga = libraryManga.fastDistinctBy { it.id }

            val profilesList = dictionaryPreferences.profileStore.getProfiles()
            _profiles.value = profilesList

            val resolver = dictionaryPreferences.profileResolver

            // Build full resolver map for all distinct library manga
            val libraryMangaProfileMap = distinctLibraryManga.associate { lm ->
                val dbManga = lm.manga
                val source = dbManga.source.let { sourceManager.getOrStub(it) }
                lm.id to resolver.resolve(
                    mangaId = lm.id,
                    sourceId = dbManga.source,
                    sourceLang = source.lang,
                ).id
            }

            // Filter library manga by active profile
            val profileFilteredLibraryManga = if (activeProfileId != null) {
                distinctLibraryManga.filter { libraryMangaProfileMap[it.id] == activeProfileId }
            } else {
                distinctLibraryManga
            }

            val filteredLibraryManga = when (statsType) {
                StatsType.All -> profileFilteredLibraryManga
                StatsType.Manga -> profileFilteredLibraryManga
                StatsType.Novels, StatsType.Anime -> emptyList()
            }

            // Build dynamic resolver map for manga
            val allMangaStats = if (titleId != null) {
                if (!isNovel && !isAnime) {
                    com.canopus.chimareader.data.MangaStatsStorage.loadAll(context).filter { it.mangaId.toString() == titleId }
                } else {
                    emptyList()
                }
            } else {
                com.canopus.chimareader.data.MangaStatsStorage.loadAll(context)
            }
            val uniqueMangaIds = allMangaStats.map { it.mangaId }.distinct()
            val mangaProfileMap = uniqueMangaIds.associateWith { mangaId ->
                if (mangaId == 0L) {
                    ""
                } else {
                    val dbManga = distinctLibraryManga.find { it.id == mangaId }?.manga
                    val source = dbManga?.source?.let { sourceManager.getOrStub(it) }
                    resolver.resolve(
                        mangaId = mangaId,
                        sourceId = dbManga?.source ?: 0L,
                        sourceLang = source?.lang ?: "",
                    ).id
                }
            }

            // Filter manga stats by profile
            val profileFilteredMangaStats = if (activeProfileId != null) {
                allMangaStats.filter { mangaProfileMap[it.mangaId] == activeProfileId }
            } else {
                allMangaStats
            }

            val libraryMangaIds = profileFilteredLibraryManga.map { it.id }.toSet()
            val libraryFilteredMangaStats = if (allRead) profileFilteredMangaStats else profileFilteredMangaStats.filter { it.mangaId in libraryMangaIds || it.mangaId == 0L }
            val filteredMangaStats = filterMangaStatsByScale(libraryFilteredMangaStats, dateScale, dateOffset)

            // Anime: the library (plus seen-but-removed entries for "all read")
            // supplies counts, while animehistory supplies watch time.
            val allAnime = if (titleId != null) {
                if (isAnime) {
                    val animeId = titleId.toLongOrNull()
                    val fromLibrary = getLibraryAnime.await().filter { it.id == animeId }
                    if (fromLibrary.isNotEmpty()) {
                        fromLibrary
                    } else {
                        getSeenAnimeNotInLibraryView.await().filter { it.id == animeId }
                    }
                } else {
                    emptyList()
                }
            } else if (statsType == StatsType.All || statsType == StatsType.Anime) {
                getLibraryAnime.await() + if (allRead) {
                    getSeenAnimeNotInLibraryView.await()
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            val distinctAnime = allAnime.fastDistinctBy { it.id }
            val animeProfileMap = distinctAnime.associate { libraryAnime ->
                val anime = libraryAnime.anime
                val source = sourceManager.getOrStub(anime.source)
                libraryAnime.id to resolver.resolve(
                    animeId = libraryAnime.id,
                    sourceId = anime.source,
                    sourceLang = source.lang,
                ).id
            }
            val profileFilteredAnime = if (activeProfileId != null) {
                distinctAnime.filter { animeProfileMap[it.id] == activeProfileId }
            } else {
                distinctAnime
            }
            val filteredAnime = when (statsType) {
                StatsType.All, StatsType.Anime -> profileFilteredAnime
                StatsType.Manga, StatsType.Novels -> emptyList()
            }

            val allAnimeHistory = when {
                titleId != null && isAnime -> {
                    val animeId = titleId.toLongOrNull() ?: 0L
                    getAllAnimeHistory.await().filter { it.animeId == animeId }
                }
                titleId == null && (statsType == StatsType.All || statsType == StatsType.Anime) -> {
                    val rawHistory = getAllAnimeHistory.await()
                    if (!allRead || activeProfileId != null) {
                        val allowedAnimeIds = profileFilteredAnime.map { it.id }.toSet()
                        rawHistory.filter { it.animeId in allowedAnimeIds }
                    } else {
                        rawHistory
                    }
                }
                else -> emptyList()
            }
            val filteredAnimeHistory = filterAnimeHistoryByScale(allAnimeHistory, dateScale, dateOffset)
            val animeWatchDuration = filteredAnimeHistory.sumOf { it.watchDuration }

            // Load and filter novels: rows carry identity, reading_stats
            // carry the numbers. Profile keys stay folder-based so existing
            // dictionary overrides keep working.
            val allDbNovels = if (titleId != null) {
                if (isNovel) {
                    runCatching { novelRepository.getAll() }.getOrNull().orEmpty()
                        .filter { it.localFolder == titleId || it.id.toString() == titleId }
                } else {
                    emptyList()
                }
            } else if (statsType == StatsType.All || statsType == StatsType.Novels) {
                // Through novel_libraryView, mirroring the manga branch above:
                // the library, plus read-but-removed entries only for "all read".
                // Reading the whole novels table listed every row that library
                // deletion left behind, since removing a novel only clears
                // favorite.
                runCatching {
                    val libraryNovels = getLibraryNovels.await()
                    if (allRead) {
                        libraryNovels + getReadNovelNotInLibraryView.await()
                    } else {
                        libraryNovels
                    }
                }.getOrNull().orEmpty()
            } else {
                emptyList()
            }

            // Build dynamic resolver map for novels
            val novelProfileMap = allDbNovels.associate { novel ->
                val key = novel.localFolder ?: novel.id.toString()
                key to resolver.resolve(novelId = key).id
            }

            val profileFilteredNovels = if (activeProfileId != null) {
                allDbNovels.filter { novel ->
                    novelProfileMap[novel.localFolder ?: novel.id.toString()] == activeProfileId
                }
            } else {
                allDbNovels
            }

            val novelStats = profileFilteredNovels.associate { novel ->
                val key = novel.localFolder ?: novel.id.toString()
                key to runCatching { novelReadingStatsRepository.getByNovelId(novel.id) }
                    .getOrNull().orEmpty().map {
                        Statistics(
                            title = novel.title,
                            dateKey = it.dateKey,
                            charactersRead = it.charactersRead,
                            readingTime = it.readingTime,
                            minReadingSpeed = it.minReadingSpeed,
                            altMinReadingSpeed = it.altMinReadingSpeed,
                            lastReadingSpeed = it.lastReadingSpeed,
                            maxReadingSpeed = it.maxReadingSpeed,
                            lastStatisticModified = 0L,
                            completedBook = it.completedBook,
                        )
                    }
            }

            // Filter novel stats by profile (keys are already filtered)
            val profileFilteredNovelStatsMap = novelStats

            val allNovelStatsList = profileFilteredNovelStatsMap.values.flatten()
            val filteredNovelStats = filterNovelStatsByScale(allNovelStatsList, dateScale, dateOffset)

            val mangaReadDuration = filteredMangaStats.sumOf { it.readingTime }
            val novelReadDurationSeconds = filteredNovelStats.sumOf { it.readingTime }
            val novelReadDurationMs = (novelReadDurationSeconds * 1000).toLong()

            val currentStatsType = if (titleId != null) {
                when {
                    isNovel -> StatsType.Novels
                    isAnime -> StatsType.Anime
                    else -> StatsType.Manga
                }
            } else {
                statsType
            }

            val totalReadDuration = when (currentStatsType) {
                StatsType.All -> mangaReadDuration + novelReadDurationMs + animeWatchDuration
                StatsType.Manga -> mangaReadDuration
                StatsType.Novels -> novelReadDurationMs
                StatsType.Anime -> animeWatchDuration
            }

            val mangaChars = filteredMangaStats.sumOf { it.charactersRead }
            val mangaTimeMs = filteredMangaStats.sumOf { it.readingTime }

            val novelChars = filteredNovelStats.sumOf { it.charactersRead }
            val novelTimeMs = novelReadDurationMs

            val totalChars = when (currentStatsType) {
                StatsType.All -> mangaChars + novelChars
                StatsType.Manga -> mangaChars
                StatsType.Novels -> novelChars
                StatsType.Anime -> 0
            }

            val readingTimeMs = when (currentStatsType) {
                StatsType.All -> mangaTimeMs + novelTimeMs
                StatsType.Manga -> mangaTimeMs
                StatsType.Novels -> novelTimeMs
                StatsType.Anime -> 0L
            }

            // All-time totals are intentionally independent of the selected date
            // scale, so the "Total time spent" card stays cumulative.
            val allTimeMangaMs = libraryFilteredMangaStats.sumOf { it.readingTime }
            val allTimeNovelMs = (allNovelStatsList.sumOf { it.readingTime } * 1000).toLong()
            val allTimeAnimeMs = when {
                titleId != null && isAnime -> allAnimeHistory.sumOf { it.watchDuration }
                titleId == null && (statsType == StatsType.All || statsType == StatsType.Anime) -> {
                    if (allRead && activeProfileId == null) {
                        getTotalWatchDuration.await()
                    } else {
                        allAnimeHistory.sumOf { it.watchDuration }
                    }
                }
                else -> 0L
            }
            val totalTimeSpent = when (currentStatsType) {
                StatsType.All -> allTimeMangaMs + allTimeNovelMs + allTimeAnimeMs
                StatsType.Manga -> allTimeMangaMs
                StatsType.Novels -> allTimeNovelMs
                StatsType.Anime -> allTimeAnimeMs
            }

            val charactersPerHour = if (readingTimeMs > 0) {
                (totalChars.toDouble() / (readingTimeMs / 3600000.0)).toInt()
            } else {
                null
            }

            val streakMangaStats = if (currentStatsType == StatsType.All || currentStatsType == StatsType.Manga) {
                libraryFilteredMangaStats
            } else {
                emptyList()
            }
            val streakNovelStats = if (currentStatsType == StatsType.All || currentStatsType == StatsType.Novels) {
                allNovelStatsList
            } else {
                emptyList()
            }
            val streakAnimeHistory = if (currentStatsType == StatsType.All || currentStatsType == StatsType.Anime) {
                allAnimeHistory
            } else {
                emptyList()
            }
            val streak = calculateStreak(streakMangaStats, streakNovelStats, streakAnimeHistory)
            val historyPoints = calculateHistoryPoints(
                streakMangaStats,
                streakNovelStats,
                streakAnimeHistory,
                dateScale,
                dateOffset,
            )

            // Calculate avg per day
            val avgDurationPerDay = if (dateScale != StatsDateScale.Day && dateScale != StatsDateScale.AllTime) {
                val (start, end) = getDateRange(dateScale, dateOffset)
                val days = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1) + 1
                totalReadDuration / days
            } else {
                null
            }

            val ankiStats = com.canopus.chimareader.data.AnkiStatsStorage.loadAll(context)
            val titleFilteredAnkiStats = if (titleId != null) {
                ankiStats.filter { it.titleId == titleId }
            } else {
                ankiStats
            }
            val filteredAnkiStats = filterAnkiStatsByScale(titleFilteredAnkiStats, dateScale, dateOffset)
            val firstProfileId = profilesList.firstOrNull()?.id
            val profileFilteredAnkiStats = if (activeProfileId != null) {
                filteredAnkiStats.filter {
                    it.profileId == activeProfileId || (it.profileId.isEmpty() && activeProfileId == firstProfileId)
                }
            } else {
                filteredAnkiStats
            }
            val totalAnkiCards = when (currentStatsType) {
                StatsType.All -> profileFilteredAnkiStats.sumOf { it.mangaCards + it.novelCards }
                StatsType.Manga -> profileFilteredAnkiStats.sumOf { it.mangaCards }
                StatsType.Novels -> profileFilteredAnkiStats.sumOf { it.novelCards }
                StatsType.Anime -> 0
            }

            val overviewStatData = StatsData.Overview(
                libraryMangaCount = when (currentStatsType) {
                    StatsType.All -> filteredLibraryManga.size + profileFilteredNovels.size + filteredAnime.size
                    StatsType.Manga -> filteredLibraryManga.size
                    StatsType.Novels -> profileFilteredNovels.size
                    StatsType.Anime -> filteredAnime.size
                },
                completedMangaCount = calculateCompletedCount(filteredLibraryManga, profileFilteredNovels, filteredAnime, currentStatsType),
                totalReadDuration = totalReadDuration,
                totalTimeSpent = totalTimeSpent,
                readingStreak = streak,
                historyPoints = historyPoints,
                avgDurationPerDay = avgDurationPerDay,
                ankiCardsAdded = totalAnkiCards,
                charactersRead = totalChars,
                charactersPerHour = charactersPerHour,
                libraryAnimeCount = filteredAnime.size,
                completedAnimeCount = calculateCompletedAnimeCount(filteredAnime),
            )

            val titlesStatData = StatsData.Titles(
                startedMangaCount = calculateStartedCount(filteredLibraryManga, allNovelStatsList, filteredAnime, currentStatsType),
                localMangaCount = when (currentStatsType) {
                    StatsType.All -> filteredLibraryManga.count { it.manga.isLocal() } + profileFilteredNovels.size
                    StatsType.Manga -> filteredLibraryManga.count { it.manga.isLocal() }
                    StatsType.Novels -> profileFilteredNovels.size
                    StatsType.Anime -> 0
                },
                startedAnimeCount = filteredAnime.count { it.hasStarted },
            )

            // Chapter calculations for novels (DB rows).
            var novelTotalChapters = 0
            var novelReadChapters = 0
            if (currentStatsType == StatsType.All || currentStatsType == StatsType.Novels) {
                val chapterRepo = Injekt.get<tachiyomi.domain.novel.repository.NovelChapterRepository>()
                profileFilteredNovels.forEach { novel ->
                    val chapters = runCatching { chapterRepo.getChaptersByNovelId(novel.id) }
                        .getOrNull().orEmpty()
                    novelTotalChapters += chapters.size
                    novelReadChapters += chapters.count { it.read }
                }
            }

            val animeTotalEpisodes = filteredAnime.sumOf { it.totalEpisodes }.toInt()
            val animeWatchedEpisodes = filteredAnime.sumOf { it.seenCount }.toInt()

            val chapterStatData = StatsData.Chapters(
                totalChapterCount = when (currentStatsType) {
                    StatsType.All -> filteredLibraryManga.sumOf { it.totalChapters }.toInt() + novelTotalChapters + animeTotalEpisodes
                    StatsType.Manga -> filteredLibraryManga.sumOf { it.totalChapters }.toInt()
                    StatsType.Novels -> novelTotalChapters
                    StatsType.Anime -> animeTotalEpisodes
                },
                readChapterCount = when (currentStatsType) {
                    StatsType.All -> filteredLibraryManga.sumOf { it.readCount }.toInt() + novelReadChapters + animeWatchedEpisodes
                    StatsType.Manga -> filteredLibraryManga.sumOf { it.readCount }.toInt()
                    StatsType.Novels -> novelReadChapters
                    StatsType.Anime -> animeWatchedEpisodes
                },
                downloadCount = when (currentStatsType) {
                    StatsType.All -> filteredLibraryManga.sumOf { downloadManager.getDownloadCount(it.manga) }
                    StatsType.Manga -> filteredLibraryManga.sumOf { downloadManager.getDownloadCount(it.manga) }
                    StatsType.Novels -> 0
                    StatsType.Anime -> 0
                },
                totalEpisodeCount = animeTotalEpisodes,
                watchedEpisodeCount = animeWatchedEpisodes,
            )

            val trackers = if (titleId != null) emptyMap() else getMangaTrackMap(filteredLibraryManga)
            val scoredTrackers = getScoredMangaTrackMap(trackers)
            val trackerStatData = StatsData.Trackers(
                trackedTitleCount = trackers.size,
                meanScore = getTrackMeanScore(scoredTrackers),
                trackerCount = if (titleId != null) 0 else loggedInTrackers.size,
            )

            mutableState.update {
                StatsScreenState.Success(
                    overview = overviewStatData,
                    titles = titlesStatData,
                    chapters = chapterStatData,
                    trackers = trackerStatData,
                    dateScale = dateScale,
                    dateOffset = dateOffset,
                    statsType = currentStatsType,
                    activeProfileId = if (titleId != null) null else activeProfileId,
                    profiles = if (titleId != null) emptyList() else profilesList,
                )
            }
        }.onEach { }.launchIn(screenModelScope)
    }

    private fun getDateRange(scale: StatsDateScale, offset: Int): Pair<LocalDate, LocalDate> {
        val now = LocalDate.now()
        return when (scale) {
            StatsDateScale.Day -> {
                val date = now.plusDays(offset.toLong())
                date to date
            }
            StatsDateScale.Week -> {
                val weekOffset = offset.toLong()
                val start = now.plusWeeks(weekOffset).with(DayOfWeek.MONDAY)
                val end = start.plusDays(6)
                start to end
            }
            StatsDateScale.Month -> {
                val monthOffset = offset.toLong()
                val start = now.plusMonths(monthOffset).withDayOfMonth(1)
                val end = start.plusMonths(1).minusDays(1)
                start to end
            }
            StatsDateScale.Year -> {
                val yearOffset = offset.toLong()
                val start = now.plusYears(yearOffset).withDayOfYear(1)
                val end = start.plusYears(1).minusDays(1)
                start to end
            }
            StatsDateScale.AllTime -> {
                LocalDate.of(2000, 1, 1) to now
            }
        }
    }

    private fun filterSessionsByScale(sessions: List<ReadingSession>, scale: StatsDateScale, offset: Int): List<ReadingSession> {
        if (scale == StatsDateScale.AllTime) return sessions
        val (start, end) = getDateRange(scale, offset)
        val startMillis = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val endMillis = end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        return sessions.filter {
            it.readAt.time in startMillis until endMillis
        }
    }

    private fun filterNovelStatsByScale(stats: List<Statistics>, scale: StatsDateScale, offset: Int): List<Statistics> {
        if (scale == StatsDateScale.AllTime) return stats
        val (start, end) = getDateRange(scale, offset)
        val startStr = start.toString()
        val endStr = end.toString()
        return stats.filter { it.dateKey in startStr..endStr }
    }

    private fun filterAnkiStatsByScale(stats: List<com.canopus.chimareader.data.AnkiStats>, scale: StatsDateScale, offset: Int): List<com.canopus.chimareader.data.AnkiStats> {
        if (scale == StatsDateScale.AllTime) return stats
        val (start, end) = getDateRange(scale, offset)
        val startStr = start.toString()
        val endStr = end.toString()
        return stats.filter { it.dateKey in startStr..endStr }
    }

    private fun filterAnimeHistoryByScale(history: List<AnimeHistory>, scale: StatsDateScale, offset: Int): List<AnimeHistory> {
        if (scale == StatsDateScale.AllTime) return history
        val (start, end) = getDateRange(scale, offset)
        val startMillis = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val endMillis = end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        return history.filter { entry ->
            val watchedAt = entry.watchedAt?.time ?: return@filter false
            watchedAt in startMillis until endMillis
        }
    }

    private fun filterMangaStatsByScale(stats: List<com.canopus.chimareader.data.MangaStats>, scale: StatsDateScale, offset: Int): List<com.canopus.chimareader.data.MangaStats> {
        if (scale == StatsDateScale.AllTime) return stats
        val (start, end) = getDateRange(scale, offset)
        val startStr = start.toString()
        val endStr = end.toString()
        return stats.filter { it.dateKey in startStr..endStr }
    }

    private fun calculateStreak(
        mangaStats: List<com.canopus.chimareader.data.MangaStats>,
        novelStats: List<Statistics>,
        animeHistory: List<AnimeHistory>,
    ): Int {
        val mangaDays = mangaStats.mapNotNull {
            try {
                LocalDate.parse(it.dateKey)
            } catch (e: Exception) {
                null
            }
        }.toSet()
        val novelDays = novelStats.mapNotNull {
            try {
                LocalDate.parse(it.dateKey)
            } catch (e: Exception) {
                null
            }
        }.toSet()
        val animeDays = animeHistory.mapNotNull { entry ->
            entry.watchedAt?.toInstant()?.atZone(ZoneId.systemDefault())?.toLocalDate()
        }.toSet()

        val allDays = (mangaDays + novelDays + animeDays).sortedDescending()
        if (allDays.isEmpty()) return 0

        var streak = 0
        var current = LocalDate.now()

        if (!allDays.contains(current)) {
            current = current.minusDays(1)
        }

        for (day in allDays) {
            if (day == current) {
                streak++
                current = current.minusDays(1)
            } else if (day.isBefore(current)) {
                break
            }
        }
        return streak
    }

    private fun calculateCompletedCount(
        libraryManga: List<LibraryManga>,
        novels: List<tachiyomi.domain.novel.model.Novel>,
        anime: List<LibraryAnime>,
        type: StatsType,
    ): Int {
        val mangaCompleted = libraryManga.count {
            it.manga.status.toInt() == SManga.COMPLETED && it.unreadCount == 0L
        }
        val novelCompleted = 0
        val animeCompleted = calculateCompletedAnimeCount(anime)

        return when (type) {
            StatsType.All -> mangaCompleted + novelCompleted + animeCompleted
            StatsType.Manga -> mangaCompleted
            StatsType.Novels -> novelCompleted
            StatsType.Anime -> animeCompleted
        }
    }

    private fun calculateCompletedAnimeCount(anime: List<LibraryAnime>): Int {
        return anime.count {
            it.anime.status == SAnime.COMPLETED.toLong() && it.unseenCount == 0L
        }
    }

    private fun calculateStartedCount(
        libraryManga: List<LibraryManga>,
        novelStats: List<Statistics>,
        anime: List<LibraryAnime>,
        type: StatsType,
    ): Int {
        val mangaStarted = libraryManga.count { it.hasStarted }
        val novelStarted = novelStats.map { it.title }.distinct().size
        val animeStarted = anime.count { it.hasStarted }

        return when (type) {
            StatsType.All -> (
                libraryManga.filter { it.hasStarted }.map { it.manga.title } +
                    novelStats.map { it.title } +
                    anime.filter { it.hasStarted }.map { it.anime.title }
                ).distinct().size
            StatsType.Manga -> mangaStarted
            StatsType.Novels -> novelStarted
            StatsType.Anime -> animeStarted
        }
    }

    private suspend fun getMangaTrackMap(libraryManga: List<LibraryManga>): Map<Long, List<Track>> {
        val loggedInTrackerIds = loggedInTrackers.map { it.id }.toHashSet()
        return libraryManga.mapNotNull { manga ->
            val tracks = getTracks.await(manga.id)
                .fastFilter { it.trackerId in loggedInTrackerIds }

            if (tracks.isEmpty()) null else manga.id to tracks
        }.toMap()
    }

    private fun getScoredMangaTrackMap(mangaTrackMap: Map<Long, List<Track>>): Map<Long, List<Track>> {
        return mangaTrackMap.mapNotNull { (mangaId, tracks) ->
            val trackList = tracks.mapNotNull { track ->
                track.takeIf { it.score > 0.0 }
            }
            if (trackList.isEmpty()) return@mapNotNull null
            mangaId to trackList
        }.toMap()
    }

    private fun getTrackMeanScore(scoredMangaTrackMap: Map<Long, List<Track>>): Double {
        return scoredMangaTrackMap
            .map { (_, tracks) ->
                tracks.map(::get10PointScore).average()
            }
            .fastFilter { !it.isNaN() }
            .average()
    }

    private fun get10PointScore(track: Track): Double {
        val service = trackerManager.get(track.trackerId)!!
        return service.get10PointScore(track)
    }

    fun toggleReadManga() {
        _allRead.update { !it }
    }

    fun setDateScale(scale: StatsDateScale) {
        _dateScale.value = scale
        _dateOffset.value = 0
    }

    fun setDateOffset(offset: Int) {
        _dateOffset.value = offset
    }

    fun setStatsType(type: StatsType) {
        _statsType.value = type
    }

    private fun calculateHistoryPoints(
        mangaStats: List<com.canopus.chimareader.data.MangaStats>,
        novelStats: List<Statistics>,
        animeHistory: List<AnimeHistory>,
        scale: StatsDateScale,
        offset: Int,
    ): List<StatsData.HistoryPoint> {
        val now = LocalDate.now()
        val (start, _) = getDateRange(scale, offset)

        return when (scale) {
            StatsDateScale.Day -> {
                val weekStart = start.with(DayOfWeek.MONDAY)
                (0..6).map { daysIntoWeek ->
                    val date = weekStart.plusDays(daysIntoWeek.toLong())
                    val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    val value = aggregateForDate(date, mangaStats, novelStats, animeHistory)
                    val pOffset = ChronoUnit.DAYS.between(now, date).toInt()
                    StatsData.HistoryPoint(label, value, pOffset)
                }
            }
            StatsDateScale.Week -> {
                val monthStart = start.plusDays(3).withDayOfMonth(1)
                val monthEnd = monthStart.plusMonths(1).minusDays(1)
                val firstMonday = monthStart.with(DayOfWeek.MONDAY)
                val lastMonday = monthEnd.with(DayOfWeek.MONDAY)
                val weeksInMonth = (ChronoUnit.WEEKS.between(firstMonday, lastMonday).toInt() + 1).coerceAtLeast(4)

                (0 until weeksInMonth).map { weeksIntoMonth ->
                    val wStart = firstMonday.plusWeeks(weeksIntoMonth.toLong())
                    val wEnd = wStart.plusDays(6)
                    val label = "W${wStart.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
                    val value = aggregateForRange(wStart, wEnd, mangaStats, novelStats, animeHistory)
                    val pOffset = ChronoUnit.WEEKS.between(
                        now.with(DayOfWeek.MONDAY),
                        wStart,
                    ).toInt()
                    StatsData.HistoryPoint(label, value, pOffset)
                }
            }
            StatsDateScale.Month -> {
                val yearStart = start.withDayOfYear(1)
                (0..11).map { monthsIntoYear ->
                    val mDate = yearStart.plusMonths(monthsIntoYear.toLong())
                    val label = mDate.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    val value = aggregateForMonth(mDate, mangaStats, novelStats, animeHistory)
                    val pOffset = ChronoUnit.MONTHS.between(
                        now.withDayOfMonth(1),
                        mDate.withDayOfMonth(1),
                    ).toInt()
                    StatsData.HistoryPoint(label, value, pOffset)
                }
            }
            StatsDateScale.Year, StatsDateScale.AllTime -> {
                (0..4).reversed().map { yearsAgo ->
                    val yDate = now.minusYears(yearsAgo.toLong())
                    val label = yDate.year.toString()
                    val yStart = yDate.withDayOfYear(1)
                    val yEnd = yDate.withDayOfYear(yDate.lengthOfYear())
                    val value = aggregateForRange(yStart, yEnd, mangaStats, novelStats, animeHistory)
                    val pOffset = -yearsAgo
                    StatsData.HistoryPoint(label, value, pOffset)
                }
            }
        }
    }

    private fun aggregateForDate(
        date: LocalDate,
        mangaStats: List<com.canopus.chimareader.data.MangaStats>,
        novelStats: List<Statistics>,
        animeHistory: List<AnimeHistory>,
    ): Long {
        val dateKey = date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val mangaValue = mangaStats
            .filter { it.dateKey == dateKey }
            .sumOf { it.readingTime }

        val novelValue = novelStats
            .filter { it.dateKey == dateKey }
            .sumOf { (it.readingTime * 1000).toLong() }

        val animeValue = animeHistory
            .filter { it.localDate() == date }
            .sumOf { it.watchDuration }

        return mangaValue + novelValue + animeValue
    }

    private fun aggregateForRange(
        start: LocalDate,
        end: LocalDate,
        mangaStats: List<com.canopus.chimareader.data.MangaStats>,
        novelStats: List<Statistics>,
        animeHistory: List<AnimeHistory>,
    ): Long {
        val startStr = start.toString()
        val endStr = end.toString()

        val mangaValue = mangaStats
            .filter { it.dateKey in startStr..endStr }
            .sumOf { it.readingTime }

        val novelValue = novelStats
            .filter { it.dateKey in startStr..endStr }
            .sumOf { (it.readingTime * 1000).toLong() }

        val animeValue = animeHistory
            .filter { entry ->
                val entryDate = entry.localDate() ?: return@filter false
                !entryDate.isBefore(start) && !entryDate.isAfter(end)
            }
            .sumOf { it.watchDuration }

        return mangaValue + novelValue + animeValue
    }

    private fun aggregateForMonth(
        monthDate: LocalDate,
        mangaStats: List<com.canopus.chimareader.data.MangaStats>,
        novelStats: List<Statistics>,
        animeHistory: List<AnimeHistory>,
    ): Long {
        val yearMonth = YearMonth.from(monthDate)

        val mangaValue = mangaStats
            .filter { s ->
                try {
                    val entryDate = LocalDate.parse(s.dateKey)
                    YearMonth.from(entryDate) == yearMonth
                } catch (e: Exception) {
                    false
                }
            }
            .sumOf { it.readingTime }

        val novelValue = novelStats
            .filter { s ->
                try {
                    val entryDate = LocalDate.parse(s.dateKey)
                    YearMonth.from(entryDate) == yearMonth
                } catch (e: Exception) {
                    false
                }
            }
            .sumOf { (it.readingTime * 1000).toLong() }

        val animeValue = animeHistory
            .filter { entry -> entry.localDate()?.let { YearMonth.from(it) == yearMonth } == true }
            .sumOf { it.watchDuration }

        return mangaValue + novelValue + animeValue
    }

    private fun AnimeHistory.localDate(): LocalDate? {
        return watchedAt?.toInstant()?.atZone(ZoneId.systemDefault())?.toLocalDate()
    }
}

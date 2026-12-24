package org.jellyfin.androidtv.fork.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Paged window for a large library grid: loads page 0 immediately for fast first paint, fetches other pages
 * on demand as the grid scrolls into them, and discards responses from an older filter generation.
 */
class LibraryGridPager(
	private val scope: CoroutineScope,
	private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
	private val pageSize: Int = GRID_PAGE_SIZE,
	private val fetch: suspend (startIndex: Int, limit: Int) -> Pair<List<BaseItemDto>, Int>,
) {
	val slots = mutableStateListOf<BaseItemDto?>()
	var total by mutableIntStateOf(0)
		private set
	var initialLoading by mutableStateOf(true)
		private set
	var loadError by mutableStateOf(false)
		private set

	private val lock = Any()
	private val loadedPages = HashSet<Int>()
	private val loadingPages = HashSet<Int>()
	private val pageJobs = HashMap<Int, Job>()
	private val mutex = Mutex()
	private var generation = 0

	suspend fun reload() {
		val gen: Int
		synchronized(lock) {
			generation++
			gen = generation
			loadedPages.clear()
			loadingPages.clear()
			pageJobs.values.forEach { it.cancel() }
			pageJobs.clear()
		}

		withContext(mainDispatcher) {
			initialLoading = true
			loadError = false
			total = 0
			slots.clear()
		}

		try {
			val (firstPage, count) = fetch(0, pageSize)
			withContext(mainDispatcher) {
				if (gen == currentGeneration()) {
					total = count
					slots.clear()
					repeat(count) { slots.add(null) }
					writeItemsLocked(0, firstPage)
					initialLoading = false
				}
			}
			synchronized(lock) { if (gen == currentGeneration()) loadedPages.add(0) }
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			withContext(mainDispatcher) {
				if (gen == currentGeneration()) {
					loadError = true
					initialLoading = false
				}
			}
		}
	}

	fun close() {
		synchronized(lock) {
			generation++
			pageJobs.values.forEach { it.cancel() }
			pageJobs.clear()
			loadingPages.clear()
		}
	}

	private fun currentGeneration(): Int = synchronized(lock) { generation }

	private fun writeItemsLocked(startIndex: Int, pageItems: List<BaseItemDto>) {
		pageItems.forEachIndexed { offset, item ->
			val idx = startIndex + offset
			if (idx in slots.indices) slots[idx] = item
		}
	}

	fun ensurePagesForRange(firstVisible: Int, lastVisible: Int) {
		val gen = currentGeneration()
		val curTotal = total
		if (curTotal <= 0) return
		val pages = pagesToLoadForVisibleRange(firstVisible, lastVisible, curTotal, pageSize)

		val toLaunch = ArrayList<Int>()
		synchronized(lock) {
			for (p in pages) {
				if (p !in loadedPages && p !in loadingPages) {
					loadingPages.add(p)
					toLaunch.add(p)
				}
			}
		}

		for (p in toLaunch) {
			val job = scope.launch {
				try {
					val (pageItems, _) = fetch(p, pageSize)
					withContext(mainDispatcher) {
						if (gen == currentGeneration()) writeItemsLocked(p, pageItems)
					}
					synchronized(lock) { if (gen == currentGeneration()) loadedPages.add(p) }
				} catch (_: CancellationException) {
					// Cancelled by new filter generation or scope end
				} catch (_: Exception) {
					// Leave page unloaded so a later scroll retries it
				} finally {
					synchronized(lock) { loadingPages.remove(p) }
				}
			}
			synchronized(lock) { pageJobs[p] = job }
		}
	}

	/** Ensures the page containing [index] is loaded and present in [slots], waiting up to [timeoutMs]. */
	suspend fun ensureLoaded(index: Int, timeoutMs: Long = 5000L): Boolean {
		if (total <= 0 || index < 0 || index >= total) return false
		val p = pageStartForIndex(index, pageSize)
		synchronized(lock) { if (p in loadedPages) return true }

		mutex.withLock {
			if (synchronized(lock) { p in loadedPages }) return true
			val gen = currentGeneration()
			val claimed = synchronized(lock) {
				if (p in loadingPages) false else { loadingPages.add(p); true }
			}
			if (claimed) {
				try {
					val (pageItems, _) = fetch(p, pageSize)
					withContext(mainDispatcher) {
						if (gen == currentGeneration()) writeItemsLocked(p, pageItems)
					}
					synchronized(lock) { if (gen == currentGeneration()) loadedPages.add(p) }
				} catch (_: Exception) {
					return false
				} finally {
					synchronized(lock) { loadingPages.remove(p) }
				}
			}
		}

		return withTimeoutOrNull(timeoutMs) {
			while (synchronized(lock) { p !in loadedPages }) delay(40)
			true
		} ?: false
	}
}

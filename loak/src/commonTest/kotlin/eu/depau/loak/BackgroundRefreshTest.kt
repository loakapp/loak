package eu.depau.loak

import eu.depau.loak.ui.core.UiState
import eu.depau.loak.ui.core.inBackground
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BackgroundRefreshTest {
	private suspend fun background(vararg states: UiState<List<Int>>) =
		flowOf(*states).inBackground { it.isEmpty() }.toList()

	@Test
	fun checkingWithACacheShowsNoIndicator() = runTest {
		val cache = listOf(1)
		assertEquals(
			listOf(UiState.Success(cache), UiState.Success(listOf(1, 2))),
			background(UiState.Loading(cache), UiState.Success(listOf(1, 2)))
		)
	}

	@Test
	fun fetchingFoundChangesShowsTheIndicator() = runTest {
		val cache = listOf(1)
		val fetching = UiState.Loading(cache, fetchingChanges = true)
		assertEquals(
			listOf(UiState.Success(cache), fetching, UiState.Success(listOf(1, 2))),
			background(UiState.Loading(cache), fetching, UiState.Success(listOf(1, 2)))
		)
	}

	@Test
	fun withoutACacheLoadingAndErrorsShow() = runTest {
		val error = UiState.Error<List<Int>>(Exception("down"), emptyList())
		assertEquals(
			listOf(UiState.Loading(emptyList()), error),
			background(UiState.Loading(emptyList()), error)
		)
	}

	@Test
	fun aFailedRefreshKeepsTheCacheWithoutAnError() = runTest {
		val cache = listOf(1)
		assertEquals(
			listOf(UiState.Success(cache)),
			background(UiState.Error(Exception("down"), cache))
		)
	}
}

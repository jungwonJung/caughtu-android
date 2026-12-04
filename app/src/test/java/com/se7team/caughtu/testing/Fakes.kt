package com.se7team.caughtu.testing

import com.se7team.caughtu.data.DataException
import com.se7team.caughtu.data.SnapshotRepository
import com.se7team.caughtu.data.model.Snapshot
import com.se7team.caughtu.data.model.SnapshotInput
import com.se7team.caughtu.data.model.SnapshotType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** In-memory SnapshotRepository that records every call. Set [failWith] to simulate a backend error. */
class FakeSnapshotRepository(
    private val types: List<SnapshotType> = listOf(SnapshotType("weekly", "Weekly check", 7, 1)),
) : SnapshotRepository {
    val items = MutableStateFlow<List<Snapshot>>(emptyList())
    val added = mutableListOf<SnapshotInput>()
    val updated = mutableListOf<Pair<String, SnapshotInput>>()
    val deleted = mutableListOf<String>()
    var failWith: String? = null

    private fun <T> result(value: () -> T): Result<T> =
        failWith?.let { Result.failure(DataException(it)) } ?: Result.success(value())

    override fun observeMySnapshots(): Flow<List<Snapshot>> = items
    override suspend fun getSnapshot(id: String) = result { items.value.first { it.id == id } }
    override suspend fun getTypes() = result { types }
    override suspend fun addSnapshot(input: SnapshotInput) = result { added += input; "new-id" }
    override suspend fun updateSnapshot(id: String, input: SnapshotInput) = result { updated += id to input; Unit }
    override suspend fun deleteSnapshot(id: String) = result { deleted += id; Unit }
}

/** Replaces Dispatchers.Main so ViewModels can run on the JVM. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

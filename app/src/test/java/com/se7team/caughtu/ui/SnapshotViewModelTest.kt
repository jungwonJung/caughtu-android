package com.se7team.caughtu.ui

import com.se7team.caughtu.data.AuthRepository
import com.se7team.caughtu.data.model.Snapshot
import com.se7team.caughtu.testing.FakeSnapshotRepository
import com.se7team.caughtu.testing.MainDispatcherRule
import com.se7team.caughtu.ui.snapshots.SnapshotEditViewModel
import com.se7team.caughtu.ui.snapshots.SnapshotListViewModel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SnapshotEditViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()
    private val repo = FakeSnapshotRepository()
    private val now = 1_800_000_000_000L

    private fun newVm(id: String? = null) = SnapshotEditViewModel(id, repo, now = { now })

    private fun SnapshotEditViewModel.fillValid() {
        onLabelChange("June check"); onTypeChange("weekly"); onDateSelected(now - 1)
        onFollowersChange("302"); onFollowingChange("281"); onNotFollowingBackChange("42")
    }

    @Test fun save_withInvalidInput_showsFieldErrors_andDoesNotCallRepository() {
        val vm = newVm()
        vm.onLabelChange("")
        vm.save()
        assertEquals("Label is required", vm.uiState.value.errors.label)
        assertTrue(repo.added.isEmpty())
    }

    @Test fun save_withValidInput_addsOnce_andFinishes() {
        val vm = newVm()
        vm.fillValid()
        vm.save()
        assertEquals(1, repo.added.size)
        assertEquals("Weekly check", repo.added.single().typeName)
        assertTrue(vm.uiState.value.isDone)
    }

    @Test fun save_whenRepositoryFails_showsReadableError_andStaysOnForm() {
        val vm = newVm()
        vm.fillValid()
        repo.failWith = "No internet connection. Please try again"
        vm.save()
        assertEquals("No internet connection. Please try again", vm.uiState.value.saveError)
        assertFalse(vm.uiState.value.isDone)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test fun save_withExportDateAfterInjectedNow_isRejectedWithoutWrite() {
        val vm = newVm()
        vm.fillValid()
        vm.onDateSelected(now + 86_400_000)
        vm.save()
        assertEquals("Export date can't be in the future", vm.uiState.value.errors.exportedAt)
        assertTrue(repo.added.isEmpty())
    }

    @Test fun edit_loadsExistingSnapshot_andSaveUpdatesInsteadOfAdding() {
        repo.items.value = listOf(Snapshot(id = "s1", label = "Old", typeId = "weekly", exportedAt = now - 1,
            followerCount = 10, followingCount = 5, notFollowingBackCount = 1))
        val vm = newVm(id = "s1")
        assertEquals("Old", vm.uiState.value.form.label)
        vm.onLabelChange("New")
        vm.save()
        assertEquals("s1" to "New", repo.updated.single().let { it.first to it.second.label })
        assertTrue(repo.added.isEmpty())
    }

    @Test fun load_whenRepositoryFails_showsLoadError() {
        repo.failWith = "You don't have access to this data"
        val vm = newVm(id = "s1")
        assertEquals("You don't have access to this data", vm.uiState.value.loadError)
    }
}

class SnapshotListViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()
    private val repo = FakeSnapshotRepository()
    private val auth = object : AuthRepository {
        var loggedOut = false
        override val currentUserEmail: String? = "alice@caughtu.test"
        override val isLoggedIn = flowOf(true)
        override val isLoggedInNow = true
        override suspend fun register(email: String, password: String) = Result.success(Unit)
        override suspend fun login(email: String, password: String) = Result.success(Unit)
        override fun logout() { loggedOut = true }
    }

    @Test fun confirmDelete_deletesThePendingItem_andShowsMessage() = runTest(mainDispatcherRule.dispatcher) {
        val item = Snapshot(id = "s1", label = "June check")
        repo.items.value = listOf(item)
        val vm = SnapshotListViewModel(repo, auth)
        vm.uiState.launchIn(backgroundScope)
        vm.askDelete(item)
        vm.confirmDelete()
        assertEquals(listOf("s1"), repo.deleted)
        assertEquals("Deleted \"June check\"", vm.uiState.value.message)
        assertNull(vm.uiState.value.pendingDelete)
    }

    @Test fun cancelDelete_neverCallsRepository() = runTest(mainDispatcherRule.dispatcher) {
        val vm = SnapshotListViewModel(repo, auth)
        vm.uiState.launchIn(backgroundScope)
        vm.askDelete(Snapshot(id = "s1"))
        vm.cancelDelete()
        assertTrue(repo.deleted.isEmpty())
    }

    @Test fun search_filtersTheLiveList() = runTest(mainDispatcherRule.dispatcher) {
        repo.items.value = listOf(Snapshot(id = "a", label = "June"), Snapshot(id = "b", label = "July"))
        val vm = SnapshotListViewModel(repo, auth)
        vm.uiState.launchIn(backgroundScope)
        vm.onQueryChange("jun")
        assertEquals(listOf("a"), vm.uiState.value.items.map { it.id })
        assertEquals(2, vm.uiState.value.totalCount)
    }
}

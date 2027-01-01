package com.mutx163.qingyu.pages.sync

import com.mutx163.qingyu.sync.SyncConflictChoice
import com.mutx163.qingyu.sync.WebdavSyncConfig
import org.junit.Assert.*
import org.junit.Test

class AiSyncSafetyRegressionTest {
    @Test fun changedEndpointRebuildsActualTransport() {
        val store = FakeConfigStore()
        val endpoints = mutableListOf<String>()
        val controller = CloudSyncController(store, FakeLocalSnapshotStore(buildSyncSnapshotBytes()),
            transportFactory = { config, _ -> endpoints += config.baseUrl; FakeRemoteTransport() }, passwordProvider = { store.password })
        assertTrue(controller.connect("me", "secret").success)
        store.config = store.config.copy(baseUrl = "https://second.example/dav/")
        controller.refreshBackups()
        assertEquals(listOf(WebdavSyncConfig().baseUrl, "https://second.example/dav/"), endpoints)
    }

    @Test fun manualFieldChangeSurvivesControllerSettingPatch() {
        val store = FakeConfigStore()
        val controller = CloudSyncController(store, FakeLocalSnapshotStore())
        store.config = store.config.copy(remoteFolder = "/manual/")
        controller.setSyncEnabled(true)
        assertEquals("/manual/", store.config.remoteFolder)
        assertTrue(store.config.enabled)
    }

    @Test fun revokedBeforeRealDownloadedApplyKeepsOriginalLocalData() {
        val remote = FakeRemoteTransport()
        val local = FakeLocalSnapshotStore(buildSyncSnapshotBytes(profileId = "original"))
        val store = FakeConfigStore()
        var allowed = true
        var applied = false
        val controller = CloudSyncController(store, local, transportFactory = { _, _ -> remote },
            snapshotApplier = { applied = true; SnapshotApplyResult.Applied },
            beforeApply = { if (allowed) null else "revoked" })
        assertTrue(controller.connect("me", "secret").success)
        seedRemoteSnapshot(remote, controller.config, buildSyncSnapshotBytes(profileId = "remote"))
        controller.syncNow()
        allowed = false
        assertEquals(SyncResultKind.FAILED, controller.resolveSyncConflict(SyncConflictChoice.KEEP_REMOTE, requireOriginalVersion = true))
        assertFalse(applied)
        assertEquals("revoked", controller.lastErrorCode)
    }

    @Test fun newerRemoteVersionCannotConsumeOriginalConflictChoice() {
        val remote = FakeRemoteTransport()
        val local = FakeLocalSnapshotStore(buildSyncSnapshotBytes(profileId = "original"))
        val store = FakeConfigStore()
        val controller = CloudSyncController(store, local, transportFactory = { _, _ -> remote })
        assertTrue(controller.connect("me", "secret").success)
        assertEquals(SyncResultKind.UPLOADED, controller.syncNow())
        seedRemoteSnapshot(remote, controller.config, buildSyncSnapshotBytes(profileId = "approved-remote"))
        local.stored = buildSyncSnapshotBytes(profileId = "new-local")
        assertEquals(SyncResultKind.CANCELLED, controller.syncNow())
        seedRemoteSnapshot(remote, controller.config, buildSyncSnapshotBytes(profileId = "later-remote"))
        val before = local.stored
        assertEquals(SyncResultKind.FAILED, controller.resolveSyncConflict(SyncConflictChoice.KEEP_REMOTE, requireOriginalVersion = true))
        assertArrayEquals(before, local.stored)
        assertEquals("sync_conflict_changed", controller.lastErrorCode)
        assertNull(controller.pendingSyncConflict)
    }
}

package com.mutx163.qingyu.pages.sync

import com.mutx163.qingyu.sync.SyncConflictChoice
import com.mutx163.qingyu.sync.WebdavSyncConfig
import org.junit.Assert.*
import org.junit.Test

class AiSyncSafetyRegressionTest {
    @Test fun sameAccountPasswordChangeReachesRealTransportOnLongLivedController() {
        val credentialHeaders = mutableListOf<String?>()
        val caller = object : com.mutx163.qingyu.sync.WebdavHttpCaller {
            override fun exchange(method: String, url: String, headers: Map<String, String>, body: ByteArray?,
                connectTimeoutMs: Int, readTimeoutMs: Int, maxResponseBytes: Long): com.mutx163.qingyu.sync.WebdavRawExchange {
                credentialHeaders.add(headers["Authorization"])
                return com.mutx163.qingyu.sync.WebdavRawExchange(207, body = "<d:multistatus xmlns:d=\"DAV:\"/>".toByteArray())
            }
        }
        val store = FakeConfigStore()
        val factory = { config: WebdavSyncConfig, password: String ->
            WebdavHttpRemoteTransport(com.mutx163.qingyu.sync.WebdavHttpTransport(
                com.mutx163.qingyu.sync.WebdavEndpoint.from(config, password)!!, caller = caller))
        }
        val longLived = CloudSyncController(store, FakeLocalSnapshotStore(), transportFactory = factory, passwordProvider = { store.password })
        assertTrue(longLived.connect("me", "p1").success)
        val originalConfig = store.config
        val manual = CloudSyncController(store, FakeLocalSnapshotStore(), transportFactory = factory, passwordProvider = { store.password })
        assertTrue(manual.connect("me", "p2").success)
        assertEquals(originalConfig, store.config)
        credentialHeaders.clear()

        assertEquals(SyncOpKind.EMPTY, longLived.refreshBackups().kind)

        assertTrue(credentialHeaders.isNotEmpty())
        assertTrue(credentialHeaders.all { it == "Basic bWU6cDI=" })
        store.clearPassword()
        assertFalse(longLived.hasActiveConnection())
    }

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

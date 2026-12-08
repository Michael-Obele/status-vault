package com.michaelobele.statusvault.state

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import sun.misc.Unsafe
import java.io.File

class StateStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val hour = 60L * 60 * 1000

    /**
     * StateStore only needs Context.filesDir. A real Context cannot be built in a plain JVM
     * unit test without Robolectric (every android.jar stub throws), so allocate the instance
     * and point its private `file` field at a temp directory.
     */
    private fun store(): StateStore {
        val unsafeField = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as Unsafe
        val instance = unsafe.allocateInstance(StateStore::class.java) as StateStore
        val fileField = StateStore::class.java.getDeclaredField("file")
        unsafe.putObject(instance, unsafe.objectFieldOffset(fileField), File(temporaryFolder.root, "state.json"))
        return instance
    }

    @Test
    fun `round trips the full document`() {
        val state = PersistedState(
            folders = listOf(
                FolderGrant("content://tree/a", "whatsapp", "Android/media/.../.Statuses", 1L, 2L)
            ),
            seen = mapOf("a" to SeenEntry(1, 2)),
            pending = mapOf("b" to PendingEntry(3)),
            settings = AppSettings(
                notifications = NotificationSettings(
                    enabled = true,
                    mode = "instant",
                    onlyAfterSeen = true,
                    intervalMinutes = 15,
                    quietHours = QuietHours(true, "22:00", "07:00")
                ),
                monitoring = MonitoringSettings(true, 15),
                saveFolder = SaveFolder("content://tree/save", "Download/StatusVault")
            ),
            saved = setOf("status-1.jpg"),
            lastScanAt = 4,
            lastNotifiedAt = 5
        )
        assertEquals(state, StateStore.parse(StateStore.serialize(state)))
    }

    @Test
    fun `missing save folder survives a round trip as null`() {
        val state = PersistedState()
        assertEquals(null, StateStore.parse(StateStore.serialize(state)).settings.saveFolder)
    }

    @Test
    fun `missing fields fall back to defaults`() {
        assertEquals(PersistedState(), StateStore.parse(JSONObject("{}")))
    }

    @Test
    fun `instant notifications are on by default`() {
        val notifications = PersistedState().settings.notifications
        assertTrue(notifications.enabled)
        assertEquals("instant", notifications.mode)
    }

    @Test
    fun `unknown fields are ignored`() {
        val json = JSONObject("""{"version":1,"futureField":{"a":1}}""")
        assertEquals(PersistedState(), StateStore.parse(json))
    }

    // ---- Seen/pending diffing and seeding ---------------------------------------------------

    @Test
    fun `markSeen seeds firstSeenAt and preserves it on later scans`() {
        val store = store()

        store.markSeen(listOf("a"), now = 1_000)
        assertEquals(SeenEntry(firstSeenAt = 1_000, seenAt = 1_000), store.snapshot().seen["a"])

        store.markSeen(listOf("a"), now = 2_000)
        assertEquals(SeenEntry(firstSeenAt = 1_000, seenAt = 2_000), store.snapshot().seen["a"])
    }

    @Test
    fun `markSeen ignores blank keys`() {
        val store = store()

        store.markSeen(listOf(""), now = 1_000)

        assertTrue(store.snapshot().seen.isEmpty())
    }

    @Test
    fun `markSeen clears matching pending entries`() {
        val store = store()
        store.addPending(listOf("a", "b"), now = 1_000)

        store.markSeen(listOf("a"), now = 2_000)

        assertEquals(setOf("b"), store.snapshot().pending.keys)
    }

    @Test
    fun `addPending keeps the first timestamp for a key`() {
        val store = store()

        store.addPending(listOf("a"), now = 1_000)
        store.addPending(listOf("a"), now = 2_000)

        assertEquals(1_000, store.snapshot().pending.getValue("a").firstSeenAt)
    }

    // ---- Expiry pruning ----------------------------------------------------------------

    @Test
    fun `prune drops entries older than 48 hours and keeps fresh ones`() {
        val store = store()
        val now = 100 * hour
        store.markSeen(listOf("stale"), now - 49 * hour)
        store.markSeen(listOf("edge"), now - 48 * hour)
        store.markSeen(listOf("fresh"), now - 47 * hour)
        store.addPending(listOf("stalePending"), now - 49 * hour)
        store.addPending(listOf("freshPending"), now - 1 * hour)

        val pruned = store.prune(now)

        assertEquals(setOf("edge", "fresh"), pruned.seen.keys)
        assertEquals(setOf("freshPending"), pruned.pending.keys)
    }

    @Test
    fun `prune is persisted for the next reader`() {
        val store = store()
        val now = 100 * hour
        store.markSeen(listOf("stale"), now - 49 * hour)

        store.prune(now)

        assertTrue(store.snapshot().seen.isEmpty())
    }

    // ---- Saved custody records ---------------------------------------------------------

    @Test
    fun `saved names are recorded and survive a round trip`() {
        val store = store()

        store.addSaved(listOf("status-1.jpg", "status-2.mp4"))

        val expected = setOf("status-1.jpg", "status-2.mp4")
        assertEquals(expected, store.snapshot().saved)
        assertEquals(expected, StateStore.parse(StateStore.serialize(store.snapshot())).saved)
    }

    @Test
    fun `removing a saved name forgets it`() {
        val store = store()
        store.addSaved(listOf("a.jpg", "b.jpg"))

        store.removeSaved(listOf("a.jpg"))

        assertEquals(setOf("b.jpg"), store.snapshot().saved)
    }
}

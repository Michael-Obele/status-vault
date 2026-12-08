package com.michaelobele.statusvault

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import android.util.Log
import androidx.activity.result.ActivityResult
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.core.copyStream
import com.michaelobele.statusvault.gallery.GallerySaver
import com.michaelobele.statusvault.gallery.SavedMediaRepository
import com.michaelobele.statusvault.gallery.SaveLocations
import com.michaelobele.statusvault.gallery.ShareService
import com.michaelobele.statusvault.media.LibraryIndex
import com.michaelobele.statusvault.media.MediaRepository
import com.michaelobele.statusvault.media.PreviewCache
import com.michaelobele.statusvault.media.StatusItem
import com.michaelobele.statusvault.media.StatusKind
import com.michaelobele.statusvault.media.ThumbnailCache
import com.michaelobele.statusvault.saf.SafRepository
import com.michaelobele.statusvault.saf.TreeGuard
import com.michaelobele.statusvault.state.FolderGrant
import com.michaelobele.statusvault.state.MonitoringSettings
import com.michaelobele.statusvault.state.NotificationSettings
import com.michaelobele.statusvault.state.QuietHours
import com.michaelobele.statusvault.state.SaveFolder
import com.michaelobele.statusvault.state.StateStore
import com.michaelobele.statusvault.work.ScanEngine
import com.michaelobele.statusvault.work.ScanScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one native plugin. Everything Android-specific lives behind it:
 * SAF, media, thumbnails, previews, the gallery, state and background work.
 */
@CapacitorPlugin(
    name = "StatusVault",
    permissions = [
        Permission(
            alias = "notifications",
            strings = [Manifest.permission.POST_NOTIFICATIONS]
        )
    ]
)
class StatusVaultPlugin : Plugin() {
    private lateinit var store: StateStore
    private lateinit var saf: SafRepository
    private lateinit var media: MediaRepository
    private lateinit var thumbs: ThumbnailCache
    private lateinit var previews: PreviewCache
    private lateinit var gallery: GallerySaver
    private lateinit var savedMedia: SavedMediaRepository
    private lateinit var sharing: ShareService

    private val index = LibraryIndex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveCancelled = AtomicBoolean(false)
    private var saveJob: Job? = null
    private var pendingFlavor = "whatsapp"

    override fun load() {
        store = StateStore(context)
        saf = SafRepository(context, store)
        media = MediaRepository()
        thumbs = ThumbnailCache(context, open = { uri -> saf.openStream(uri) })
        previews = PreviewCache(context)
        gallery = GallerySaver(context)
        savedMedia = SavedMediaRepository(context, store)
        sharing = ShareService(context)
        // One owner re-reads both settings; notifications and monitoring are independent.
        applySchedule()
    }

    /** WorkManager has one owner: it reads both toggles so neither cancels the other. */
    private fun applySchedule() {
        val settings = store.snapshot().settings
        val intervals = buildList {
            if (settings.notifications.enabled) add(settings.notifications.intervalMinutes)
            if (settings.monitoring.enabled) add(settings.monitoring.intervalMinutes)
        }
        if (intervals.isEmpty()) ScanScheduler.cancel(context)
        else ScanScheduler.schedule(context, intervals.min())
    }

    override fun handleOnDestroy() {
        saveCancelled.set(true)
        scope.cancel()
    }

    // ---- Folders ---------------------------------------------------------------------------

    /** A save folder must never be the status source (or below it). */
    private fun isStatusSource(uri: Uri): Boolean =
        store.snapshot().folders.any { TreeGuard.isUnder(uri, Uri.parse(it.uri)) }

    @PluginMethod
    fun pickFolder(call: PluginCall) {
        pendingFlavor = call.getString("flavor") ?: "whatsapp"
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            putExtra("android.content.extra.SHOW_ADVANCED", true)
            initialDocument(pendingFlavor)?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        }
        startActivityForResult(call, intent, "pickFolderResult")
    }

    @ActivityCallback
    private fun pickFolderResult(call: PluginCall, result: ActivityResult) {
        if (result.resultCode != Activity.RESULT_OK) {
            call.reject("Folder picking cancelled", ErrorCodes.JOB_CANCELLED)
            return
        }
        val uri = result.data?.data
        if (uri == null) {
            call.reject("No folder selected", ErrorCodes.FOLDER_INVALID)
            return
        }
        val flavor = pendingFlavor
        // Validate off the main thread: listing a whole .Statuses tree can take a while.
        scope.launch {
            try {
                try {
                    saf.takePersistable(uri)
                } catch (error: SecurityException) {
                    call.reject("Android did not keep the folder", ErrorCodes.PERMISSION_DENIED, error)
                    return@launch
                }
                // Validate first: a bad pick must leave the previous working grant alone.
                val validation = saf.validate(uri, requireStoredGrant = false)
                if (!validation.ok) {
                    saf.releaseUnused(uri)
                    call.reject(validation.reason ?: "No status files found", ErrorCodes.FOLDER_INVALID)
                    return@launch
                }
                val old = store.snapshot().folders.firstOrNull { it.flavor == flavor }
                val grant = FolderGrant(
                    uri = uri.toString(),
                    flavor = flavor,
                    displayPath = SafRepository.displayPath(uri),
                    grantedAt = System.currentTimeMillis()
                )
                store.upsertFolder(grant)
                if (old != null && old.uri != grant.uri) saf.releaseUnused(Uri.parse(old.uri))
                call.resolve(grant.toJs())
            } catch (error: CancellationException) {
                call.reject("Cancelled", ErrorCodes.JOB_CANCELLED)
            } catch (error: Throwable) {
                // Without this the exception would escape scope.launch and crash the process.
                reject(call, error)
            }
        }
    }

    @PluginMethod
    fun listFolders(call: PluginCall) {
        runCall(call) {
            val array = JSArray()
            store.folders().forEach { array.put(it.toJs()) }
            call.resolve(JSObject().put("value", array))
        }
    }

    @PluginMethod
    fun revokeFolder(call: PluginCall) {
        val uri = call.getString("uri") ?: return call.reject("Missing uri", ErrorCodes.FOLDER_INVALID)
        runCall(call) {
            store.removeFolder(uri)
            saf.releaseUnused(Uri.parse(uri))
            call.resolve()
        }
    }

    @PluginMethod
    fun validateFolder(call: PluginCall) {
        val uri = call.getString("uri") ?: return call.reject("Missing uri", ErrorCodes.FOLDER_INVALID)
        runCall(call) {
            val result = saf.validate(Uri.parse(uri))
            val payload = JSObject().put("ok", result.ok).put("fileCount", result.fileCount)
            result.reason?.let { payload.put("reason", it) }
            call.resolve(payload)
        }
    }

    // ---- Library ---------------------------------------------------------------------------

    @PluginMethod
    fun listStatuses(call: PluginCall) {
        val uri = call.getString("uri") ?: return call.reject("Missing uri", ErrorCodes.FOLDER_INVALID)
        runCall(call) {
            val grant = saf.requireGrant(Uri.parse(uri))
            val items = media.list(grant, saf)
            index.replace(items)
            val array = JSArray()
            items.forEach { array.put(it.toJs()) }
            call.resolve(JSObject().put("value", array))
        }
    }

    @PluginMethod
    fun getThumbnail(call: PluginCall) {
        val key = call.getString("key") ?: return call.reject("Missing key", ErrorCodes.FILE_GONE)
        val size = (call.getInt("size") ?: 256).coerceIn(64, 512)
        runCall(call) {
            val item = itemFor(key)
            val cached = thumbs.isCached(item, size)
            val file = thumbs.fileFor(item, size)
            call.resolve(JSObject().put("url", cacheUrl(file)).put("cached", cached))
        }
    }

    @PluginMethod
    fun prefetchThumbnails(call: PluginCall) {
        val keys = stringList(call, "keys")
        runCall(call) {
            for (key in keys.take(MAX_PREFETCH)) {
                runCatching {
                    val item = itemFor(key)
                    thumbs.fileFor(item)
                }
            }
            call.resolve()
        }
    }

    @PluginMethod
    fun preparePreview(call: PluginCall) {
        val key = call.getString("key") ?: return call.reject("Missing key", ErrorCodes.FILE_GONE)
        runCall(call) {
            val item = itemFor(key)
            val (file, token) = previews.prepare(item) { uri -> saf.openStream(uri) }
            call.resolve(JSObject().put("url", cacheUrl(file)).put("token", token))
        }
    }

    @PluginMethod
    fun releasePreview(call: PluginCall) {
        val token = call.getString("token") ?: return call.reject("Missing token", ErrorCodes.INTERNAL)
        previews.release(token)
        call.resolve()
    }

    // ---- Saving and sharing ----------------------------------------------------------------

    @PluginMethod
    fun saveMany(call: PluginCall) {
        if (saveJob?.isActive == true) {
            return call.reject("A save is already running", ErrorCodes.INTERNAL)
        }
        val keys = stringList(call, "keys")
        if (keys.isEmpty()) return call.reject("Nothing selected", ErrorCodes.FILE_GONE)
        val album = sanitizeAlbum(call.getString("album"))
        val saveFolder = store.snapshot().settings.saveFolder
        if (saveFolder != null && isStatusSource(Uri.parse(saveFolder.uri))) {
            return call.reject(
                "Save folder overlaps a WhatsApp status folder",
                ErrorCodes.SAVE_FOLDER_CONFLICT
            )
        }
        saveCancelled.set(false)
        saveJob = scope.launch {
            var saved = 0
            var failed = 0
            var skipped = 0
            val failures = JSArray()
            try {
                // Listing the save folder can fail (revoked grant); keep it inside try so
                // the promise is always rejected instead of dying with the coroutine.
                val existing = savedMedia.list(saveFolder, withThumbnails = false).map { it.name }.toMutableSet()
                for ((position, key) in keys.withIndex()) {
                    if (saveCancelled.get()) throw VaultException(ErrorCodes.JOB_CANCELLED)
                    try {
                        val item = itemFor(key)
                        val name = gallery.displayName(item)
                        if (!existing.add(name)) {
                            skipped++
                            val skipProgress = JSObject()
                                .put("completed", position + 1)
                                .put("total", keys.size)
                                .put("failed", failed)
                            withContext(Dispatchers.Main) { notifyListeners("saveProgress", skipProgress) }
                            continue
                        }
                        val savedUri = saf.openStream(item.uri).use { input ->
                            if (saveFolder != null) {
                                gallery.saveToTree(Uri.parse(saveFolder.uri), item, input) { saveCancelled.get() }
                            } else {
                                gallery.save(item, input, album) { saveCancelled.get() }
                            }
                        }
                        // Custody: only files this app wrote may appear in Saved or be deleted.
                        store.addSaved(listOf(savedUri.toString()))
                        saved++
                    } catch (error: VaultException) {
                        if (error.code == ErrorCodes.JOB_CANCELLED) throw error
                        failed++
                        failures.put(JSObject().put("key", key).put("code", error.code))
                    } catch (error: Exception) {
                        failed++
                        failures.put(JSObject().put("key", key).put("code", ErrorCodes.INTERNAL))
                    }
                    val progress = JSObject()
                        .put("completed", position + 1)
                        .put("total", keys.size)
                        .put("failed", failed)
                    withContext(Dispatchers.Main) { notifyListeners("saveProgress", progress) }
                }
                call.resolve(
                    JSObject()
                        .put("saved", saved)
                        .put("failed", failed)
                        .put("skipped", skipped)
                        .put("failures", failures)
                )
            } catch (error: Throwable) {
                reject(call, error)
            }
        }
    }

    @PluginMethod
    fun cancelSave(call: PluginCall) {
        saveCancelled.set(true)
        call.resolve()
    }

    @PluginMethod
    fun share(call: PluginCall) {
        val key = call.getString("key") ?: return call.reject("Missing key", ErrorCodes.FILE_GONE)
        runCall(call) {
            val item = itemFor(key)
            val directory = File(context.cacheDir, "share").apply { mkdirs() }
            directory.listFiles()?.forEach { it.delete() }
            val file = File(directory, gallery.displayName(item))
            saf.openStream(item.uri).use { input ->
                file.outputStream().use { output -> copyStream(input, output) }
            }
            withContext(Dispatchers.Main) { sharing.share(activity, file, item.mime) }
            call.resolve()
        }
    }

    // ---- Where saves land ------------------------------------------------------------------

    @PluginMethod
    fun getSaveFolder(call: PluginCall) {
        val folder = store.snapshot().settings.saveFolder
        val payload = if (folder == null) {
            JSONObject.NULL
        } else {
            JSObject().put("uri", folder.uri).put("displayPath", folder.displayPath)
        }
        call.resolve(JSObject().put("value", payload))
    }

    @PluginMethod
    fun pickSaveFolder(call: PluginCall) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            putExtra("android.content.extra.SHOW_ADVANCED", true)
        }
        startActivityForResult(call, intent, "pickSaveFolderResult")
    }

    @ActivityCallback
    private fun pickSaveFolderResult(call: PluginCall, result: ActivityResult) {
        if (result.resultCode != Activity.RESULT_OK) {
            call.reject("Folder picking cancelled", ErrorCodes.JOB_CANCELLED)
            return
        }
        val uri = result.data?.data
        if (uri == null) {
            call.reject("No folder selected", ErrorCodes.FOLDER_INVALID)
            return
        }
        try {
            saf.takePersistable(uri, write = true)
        } catch (error: SecurityException) {
            call.reject("Android did not keep that folder", ErrorCodes.PERMISSION_DENIED, error)
            return
        }
        if (isStatusSource(uri)) {
            // The tree may still be a status source: keep that role's grant intact.
            runCatching { saf.releaseUnused(uri) }
            call.reject(
                "A save folder cannot be the WhatsApp status folder",
                ErrorCodes.SAVE_FOLDER_CONFLICT
            )
            return
        }
        val old = store.snapshot().settings.saveFolder
        val folder = SaveFolder(uri.toString(), SafRepository.displayPath(uri))
        store.setSaveFolder(folder)
        // Choosing a new folder drops the old persisted grant; otherwise it leaks forever.
        if (old != null && old.uri != folder.uri) runCatching { saf.releaseUnused(Uri.parse(old.uri)) }
        call.resolve(
            JSObject().put("value", JSObject().put("uri", folder.uri).put("displayPath", folder.displayPath))
        )
    }

    @PluginMethod
    fun clearSaveFolder(call: PluginCall) {
        val folder = store.snapshot().settings.saveFolder
        store.setSaveFolder(null)
        folder?.let { runCatching { saf.releaseUnused(Uri.parse(it.uri)) } }
        call.resolve()
    }

    /** Open the folder (or the newest saved file) so the user can see where it landed. */
    @PluginMethod
    fun openSaveFolder(call: PluginCall) {
        runCall(call) {
            val folder = store.snapshot().settings.saveFolder
            val newest = savedMedia.list(folder, withThumbnails = false).firstOrNull()
            if (newest != null) {
                savedMedia.open(newest.uri)
                call.resolve()
                return@runCall
            }
            if (folder != null) {
                val document = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, Uri.parse(folder.uri))
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(document?.uri ?: Uri.parse(folder.uri), "resource/folder")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(view)
                    call.resolve()
                    return@runCall
                } catch (_: Exception) {
                    // Fall through to the plain message below.
                }
            }
            throw VaultException(ErrorCodes.FILE_GONE, "Nothing saved yet")
        }
    }

    // ---- Saved library ---------------------------------------------------------------------

    @PluginMethod
    fun listSaved(call: PluginCall) {
        runCall(call) {
            val array = JSArray()
            savedMedia.list(store.snapshot().settings.saveFolder).forEach { entry ->
                array.put(
                    JSObject()
                        .put("uri", entry.uri.toString())
                        .put("name", entry.name)
                        .put("mime", entry.mime)
                        .put("kind", entry.kind.wire)
                        .put("size", entry.size)
                        .put("savedAt", entry.savedAt)
                        .put("album", entry.album)
                        .put("thumbUrl", entry.thumbFile?.let { cacheUrl(it) } ?: JSONObject.NULL)
                )
            }
            call.resolve(JSObject().put("value", array))
        }
    }

    @PluginMethod
    fun getSavedKeys(call: PluginCall) {
        val keys = stringList(call, "keys")
        runCall(call) {
            // A missing or gone save folder just means no keys are saved. The saved
            // files on disk are the ledger: no StateStore custody is required here.
            val saved = runCatching {
                savedMedia.list(store.snapshot().settings.saveFolder, withThumbnails = false)
            }.getOrDefault(emptyList())
            val tokens = saved.mapNotNull { it.keyToken }.map { it.lowercase() }.toSet()
            // Exact names remain a fallback for legacy files that carry no token.
            val legacyNames = saved.filter { it.keyToken == null }.map { it.name }.toSet()
            val array = JSArray()
            for (key in keys) {
                val token = SaveLocations.StatusKey.keyTokenOf(key).lowercase()
                val name = runCatching { gallery.displayName(itemFor(key)) }.getOrNull()
                if (token in tokens || (name != null && name in legacyNames)) array.put(key)
            }
            call.resolve(JSObject().put("value", array))
        }
    }

    @PluginMethod
    fun deleteSaved(call: PluginCall) {
        val uris = stringList(call, "uris")
        runCall(call) {
            savedMedia.delete(uris)
            call.resolve()
        }
    }

    @PluginMethod
    fun openSaved(call: PluginCall) {
        val uri = call.getString("uri") ?: return call.reject("Missing uri", ErrorCodes.FILE_GONE)
        runCall(call) {
            // Only a URI the Saved tab actually listed may be opened.
            val allowed = savedMedia.list(store.snapshot().settings.saveFolder, withThumbnails = false)
                .any { it.uri.toString() == uri }
            if (!allowed) throw VaultException(ErrorCodes.FILE_GONE)
            savedMedia.open(Uri.parse(uri))
            call.resolve()
        }
    }

    // ---- Seen and notifications ------------------------------------------------------------

    @PluginMethod
    fun markSeen(call: PluginCall) {
        val keys = stringList(call, "keys")
        runCall(call) {
            store.markSeen(keys, System.currentTimeMillis())
            call.resolve()
        }
    }

    @PluginMethod
    fun getNewCount(call: PluginCall) {
        runCall(call) {
            val state = store.snapshot()
            call.resolve(JSObject().put("value", state.pending.keys.count { it !in state.seen }))
        }
    }

    @PluginMethod
    fun getNewKeys(call: PluginCall) {
        runCall(call) {
            val state = store.snapshot()
            val array = JSArray()
            state.pending.keys.filter { it !in state.seen }.forEach { array.put(it) }
            call.resolve(JSObject().put("value", array))
        }
    }

    @PluginMethod
    fun clearSeen(call: PluginCall) {
        runCall(call) {
            store.clearSeen()
            call.resolve()
        }
    }

    @PluginMethod
    fun getNotificationSettings(call: PluginCall) {
        call.resolve(store.snapshot().settings.notifications.toJs())
    }

    @PluginMethod
    fun setNotificationSettings(call: PluginCall) {
        val current = store.snapshot().settings.notifications
        val quiet = call.getObject("quietHours")
        val next = NotificationSettings(
            enabled = call.getBoolean("enabled") ?: current.enabled,
            mode = call.getString("mode") ?: current.mode,
            onlyAfterSeen = call.getBoolean("onlyAfterSeen") ?: current.onlyAfterSeen,
            intervalMinutes = (call.getInt("intervalMinutes") ?: current.intervalMinutes).coerceAtLeast(15),
            quietHours = QuietHours(
                enabled = quiet?.optBoolean("enabled", current.quietHours.enabled) ?: current.quietHours.enabled,
                start = quiet?.optString("start", current.quietHours.start) ?: current.quietHours.start,
                end = quiet?.optString("end", current.quietHours.end) ?: current.quietHours.end
            )
        )
        store.setNotificationSettings(next)
        applySchedule()
        call.resolve()
    }

    @PluginMethod
    fun requestNotificationPermission(call: PluginCall) {
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            call.resolve(JSObject().put("granted", true))
            return
        }
        requestPermissionForAlias("notifications", call, "notificationPermissionCallback")
    }

    @PermissionCallback
    private fun notificationPermissionCallback(call: PluginCall) {
        val granted = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        call.resolve(JSObject().put("granted", granted))
    }

    @PluginMethod
    fun hasNotificationAccess(call: PluginCall) {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
        call.resolve(JSObject().put("value", enabled))
    }

    @PluginMethod
    fun openNotificationAccessSettings(call: PluginCall) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        call.resolve()
    }

    // ---- Monitoring ------------------------------------------------------------------------

    @PluginMethod
    fun setMonitoring(call: PluginCall) {
        val enabled = call.getBoolean("enabled") ?: false
        val interval = (call.getInt("intervalMinutes") ?: 30).coerceAtLeast(15)
        store.setMonitoring(MonitoringSettings(enabled, interval))
        applySchedule()
        call.resolve(JSObject().put("scheduled", enabled))
    }

    @PluginMethod
    fun getMonitoring(call: PluginCall) {
        val state = store.snapshot()
        call.resolve(
            JSObject()
                .put("enabled", state.settings.monitoring.enabled)
                .put("intervalMinutes", state.settings.monitoring.intervalMinutes)
                .put("lastRunAt", state.lastScanAt ?: JSONObject.NULL)
        )
    }

    @PluginMethod
    fun runScanNow(call: PluginCall) {
        runCall(call) {
            val result = ScanEngine(context).scan()
            if (!result.hadAccess) throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
            call.resolve(JSObject().put("newCount", result.newCount))
        }
    }

    // ---- Privacy ---------------------------------------------------------------------------

    @PluginMethod
    fun setSystemBars(call: PluginCall) {
        val dark = call.getBoolean("dark") ?: false
        activity.runOnUiThread {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
            call.resolve()
        }
    }

    @PluginMethod
    fun clearPreviewCache(call: PluginCall) {
        runCall(call) {
            val freed = previews.clear() + thumbs.clear()
            call.resolve(JSObject().put("freedBytes", freed))
        }
    }

    @PluginMethod
    fun getCacheInfo(call: PluginCall) {
        runCall(call) {
            call.resolve(JSObject().put("bytes", previews.size() + thumbs.size()))
        }
    }

    // ---- Helpers ---------------------------------------------------------------------------

    private fun runCall(call: PluginCall, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                call.reject("Cancelled", ErrorCodes.JOB_CANCELLED)
            } catch (error: Throwable) {
                reject(call, error)
            }
        }
    }

    private fun reject(call: PluginCall, error: Throwable) {
        when (error) {
            is VaultException -> call.reject(error.message ?: error.code, error.code)
            is SecurityException -> call.reject("Folder access was lost", ErrorCodes.FOLDER_NOT_GRANTED)
            else -> {
                val exception = error as? Exception ?: Exception(error)
                call.reject(exception.message ?: "Unexpected error", ErrorCodes.INTERNAL, exception)
            }
        }
    }

    private fun stringList(call: PluginCall, name: String): List<String> {
        val array = call.getArray(name) ?: return emptyList()
        return try {
            array.toList()
        } catch (error: Exception) {
            Log.w(TAG, "Ignoring malformed $name list", error)
            emptyList()
        }
    }

    /** MediaStore RELATIVE_PATH must never receive separators or traversal from the bridge. */
    private fun sanitizeAlbum(value: String?): String {
        val safe = value
            ?.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == ' ' || it == '_' || it == '-' }
            ?.trim()
            ?.take(64)
        return if (safe.isNullOrEmpty()) SaveLocations.DEFAULT_ALBUM else safe
    }

    /** Resolve a key, rebuilding the index when the process restarted since listing. */
    private fun itemFor(key: String): StatusItem {
        index.get(key)?.let { return it }
        val rebuilt = store.snapshot().folders.flatMap { folder ->
            runCatching { media.list(folder, saf) }.getOrDefault(emptyList())
        }
        index.merge(rebuilt)
        return index.get(key) ?: throw VaultException(ErrorCodes.FILE_GONE)
    }

    private fun cacheUrl(file: File): String {
        val base = bridge.localUrl.trimEnd('/')
        return "$base/_capacitor_file_${file.absolutePath}"
    }

    private fun initialDocument(flavor: String): Uri? = try {
        val documentId = if (flavor == "business") {
            "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
        } else {
            "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
        }
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", documentId)
    } catch (_: Exception) {
        null
    }

    private fun StatusItem.toJs(): JSObject = JSObject()
        .put("key", key)
        .put("name", name)
        .put("mime", mime)
        .put("kind", kind.wire)
        .put("flavor", flavor)
        .put("size", size)
        .put("modifiedAt", modifiedAt)
        .put("expiresAt", expiresAt)
        .put("thumbUrl", thumbs.cachedFile(this)?.let { cacheUrl(it) } ?: JSONObject.NULL)

    companion object {
        private const val MAX_PREFETCH = 24
        private const val TAG = "StatusVault"
    }
}

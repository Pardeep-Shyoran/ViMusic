package com.pardeepshyoran.vimusic.ui.screens.settings

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.DatabaseInitializer
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.databaseLock
import com.pardeepshyoran.vimusic.databasePath
import com.pardeepshyoran.vimusic.internal
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.queueDispatcher
import com.pardeepshyoran.vimusic.service.PlayerService
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.PreferencesBackup
import com.pardeepshyoran.vimusic.utils.intent
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.concurrent.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val databaseIoScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

@ExperimentalAnimationApi
@Composable
fun DatabaseSettings() {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val (colorPalette) = LocalAppearance.current

    val eventsCount by remember {
        Database.eventsCount().distinctUntilChanged()
    }.collectAsState(initial = 0)

    val backupLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.sqlite3")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            databaseIoScope.launch {
                val result = withContext(queueDispatcher) {
                    databaseLock.withLock {
                        runCatching {
                            val dbPath = Database.internal.databasePath ?: error("Database path unavailable")
                            Database.checkpoint()

                            appContext.contentResolver.openOutputStream(uri)
                                ?.use { outputStream ->
                                    FileInputStream(dbPath).use { inputStream ->
                                        inputStream.copyTo(outputStream)
                                    }
                                } ?: error("Couldn't open output stream")
                        }
                    }
                }

                result.onSuccess {
                    appContext.toast("Database backed up")
                }.onFailure { error ->
                    appContext.toast(error.message ?: "Failed to backup database")
                }
            }
        }

    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            databaseIoScope.launch {
                var didSuppressQueueSave = false
                val result = withContext(queueDispatcher) {
                    runCatching {
                        val dbPath = Database.internal.databasePath ?: error("Database path unavailable")
                        val dbFile = File(dbPath)
                        val tempFile = File("$dbPath.restore.tmp")
                        val backupFile = File(dbFile.parentFile, "data.db.bak")
                        var databaseClosed = false
                        var backupCreated = false
                        var overwritingDb = false

                        try {
                            val usableBeforeCopy = dbFile.parentFile?.usableSpace ?: 0L
                            if (usableBeforeCopy in 1 until MIN_RESTORE_FREE_BYTES) {
                                error("Insufficient storage space to restore database")
                            }

                            appContext.contentResolver.openInputStream(uri)
                                ?.use { inputStream ->
                                    FileOutputStream(tempFile).use { outputStream ->
                                        copyStreamBounded(
                                            inputStream = inputStream,
                                            outputStream = outputStream,
                                            maxBytes = MAX_DATABASE_RESTORE_BYTES
                                        )
                                        outputStream.fd.sync()
                                    }
                                } ?: error("Couldn't open backup file")

                            validateRestoreDatabase(tempFile)

                            val usableAfterCopy = dbFile.parentFile?.usableSpace ?: 0L
                            val requiredForSwap = tempFile.length() * 2L + MIN_RESTORE_FREE_BYTES
                            if (usableAfterCopy in 1 until requiredForSwap) {
                                error("Insufficient storage space to replace database")
                            }

                            // Stop PlayerService and suppress queue writes before closing/replacing the DB
                            PlayerService.suppressQueueSaveForRestore(true)
                            didSuppressQueueSave = true
                            withContext(Dispatchers.Main) {
                                appContext.stopService(appContext.intent<PlayerService>())
                            }

                            databaseLock.withLock {
                                Database.checkpoint()
                                databaseClosed = true
                                Database.internal.close()

                                deleteDatabaseSidecarFiles(dbPath)

                                if (dbFile.exists()) {
                                    copyFileSync(dbFile, backupFile)
                                    backupCreated = true
                                }

                                overwritingDb = true
                                copyFileSync(tempFile, dbFile)

                                deleteDatabaseSidecarFiles(dbPath)
                                backupFile.delete()
                            }
                        } catch (error: Throwable) {
                            if (databaseClosed) {
                                databaseLock.withLock {
                                    if (overwritingDb && backupCreated && backupFile.exists()) {
                                        try {
                                            deleteDatabaseSidecarFiles(dbPath)
                                            copyFileSync(backupFile, dbFile)
                                            deleteDatabaseSidecarFiles(dbPath)
                                            backupFile.delete()
                                        } catch (_: Throwable) {
                                        }
                                    } else if (backupCreated) {
                                        try {
                                            backupFile.delete()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                    try {
                                        DatabaseInitializer.reopen(appContext)
                                    } catch (_: Throwable) {
                                    }
                                }
                            }
                            throw error
                        } finally {
                            tempFile.delete()
                            deleteDatabaseSidecarFiles(tempFile.path)
                        }
                    }
                }

                result.onSuccess {
                    DatabaseInitializer.reopen(appContext)
                    appContext.toast("Database restored; restarting app...")
                    val restartIntent = appContext.packageManager
                        .getLaunchIntentForPackage(appContext.packageName)
                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    if (restartIntent != null) {
                        appContext.startActivity(restartIntent)
                    }
                    (context as? android.app.Activity)?.finishAffinity()
                }.onFailure { error ->
                    if (didSuppressQueueSave) {
                        PlayerService.suppressQueueSaveForRestore(false)
                    }
                    appContext.toast(error.message ?: "Failed to restore database")
                }
            }
        }

    val exportPrefsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            databaseIoScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = PreferencesBackup.exportToJson(appContext.preferences)
                        appContext.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Couldn't open output stream")
                    }
                }
                result.onSuccess {
                    appContext.toast("Preferences exported")
                }.onFailure { error ->
                    appContext.toast(error.message ?: "Failed to export preferences")
                }
            }
        }

    val importPrefsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            databaseIoScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val jsonText = appContext.contentResolver.openInputStream(uri)?.use { input ->
                            readBoundedUtf8Text(input, MAX_PREFERENCES_JSON_BYTES)
                        } ?: error("Couldn't open preferences file")
                        PreferencesBackup.importFromJson(appContext.preferences, jsonText)
                    }
                }
                result.onSuccess { count ->
                    appContext.toast("Imported $count preferences")
                }.onFailure { error ->
                    appContext.toast(error.message ?: "Failed to import preferences")
                }
            }
        }

    Column(
        modifier = Modifier
            .background(colorPalette.background0)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    .asPaddingValues()
            )
    ) {
        Header(title = "Database")

        SettingsEntryGroupText(title = "CLEANUP")

        SettingsEntry(
            title = "Reset quick picks",
            text = if (eventsCount > 0) {
                "Delete $eventsCount playback events"
            } else {
                "Quick picks are cleared"
            },
            isEnabled = eventsCount > 0,
            onClick = { query(Database::clearEvents) }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "BACKUP")

        SettingsDescription(text = "Personal preferences (i.e. the theme mode) and the cache are excluded.")

        SettingsEntry(
            title = "Backup",
            text = "Export the database to the external storage",
            onClick = {
                @SuppressLint("SimpleDateFormat")
                val dateFormat = SimpleDateFormat("yyyyMMddHHmmss")

                try {
                    backupLauncher.launch("vimusic_${dateFormat.format(Date())}.db")
                } catch (e: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to create documents")
                }
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "RESTORE")

        ImportantSettingsDescription(text = "Existing data will be overwritten.\n${context.applicationInfo.nonLocalizedLabel} will automatically close itself after restoring the database.")

        SettingsEntry(
            title = "Restore",
            text = "Import the database from the external storage",
            onClick = {
                try {
                    restoreLauncher.launch(
                        arrayOf(
                            "application/vnd.sqlite3",
                            "application/x-sqlite3",
                            "application/octet-stream"
                        )
                    )
                } catch (e: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to open documents")
                }
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "PREFERENCES")

        SettingsDescription(text = "Export or restore app settings (theme, audio quality, lyrics provider, player layout) as a JSON file.")

        SettingsEntry(
            title = "Export preferences",
            text = "Save app preferences as JSON",
            onClick = {
                @SuppressLint("SimpleDateFormat")
                val dateFormat = SimpleDateFormat("yyyyMMddHHmmss")
                try {
                    exportPrefsLauncher.launch("vimusic_prefs_${dateFormat.format(Date())}.json")
                } catch (_: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to create documents")
                }
            }
        )

        SettingsEntry(
            title = "Import preferences",
            text = "Restore app preferences from JSON",
            onClick = {
                try {
                    importPrefsLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream")
                    )
                } catch (_: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to open documents")
                }
            }
        )
    }
}

private const val MAX_PREFERENCES_JSON_BYTES = 1_048_576 // 1 MiB, matches PreferencesBackup
private const val MAX_DATABASE_RESTORE_BYTES = 256L * 1024L * 1024L // 256 MiB
private const val MIN_RESTORE_FREE_BYTES = 4L * 1024L * 1024L // 4 MiB safety margin

private val SQLITE_HEADER = "SQLite format 3\u0000".encodeToByteArray()

private fun readBoundedUtf8Text(inputStream: InputStream, maxBytes: Int): String {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    val output = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = inputStream.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            error("Preferences file is too large (max ${maxBytes / (1024 * 1024)} MB)")
        }
        output.write(buffer, 0, read)
    }
    return output.toString(Charsets.UTF_8.name())
}

private fun copyStreamBounded(
    inputStream: InputStream,
    outputStream: FileOutputStream,
    maxBytes: Long
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = inputStream.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            error("Backup file is too large (max ${maxBytes / (1024L * 1024L)} MB)")
        }
        outputStream.write(buffer, 0, read)
    }
}

private fun isValidSqliteHeader(file: File): Boolean {
    if (!file.isFile || file.length() < SQLITE_HEADER.size) return false
    val header = ByteArray(SQLITE_HEADER.size)
    FileInputStream(file).use { input ->
        var totalRead = 0
        while (totalRead < header.size) {
            val read = input.read(header, totalRead, header.size - totalRead)
            if (read <= 0) return false
            totalRead += read
        }
    }
    return header.contentEquals(SQLITE_HEADER)
}

private val REQUIRED_RESTORE_TABLES = setOf("Song", "Playlist", "Format")

private fun validateRestoreDatabase(file: File) {
    if (!isValidSqliteHeader(file)) {
        error("Selected file is not a valid SQLite database")
    }

    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { sqliteDb ->
        val version = sqliteDb.version
        if (version !in 1..25) {
            error("Unsupported database version: $version")
        }

        val foundTables = mutableSetOf<String>()
        sqliteDb.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN ('Song', 'Playlist', 'Format')",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(0)?.let(foundTables::add)
            }
        }

        if (!foundTables.containsAll(REQUIRED_RESTORE_TABLES)) {
            val missing = (REQUIRED_RESTORE_TABLES - foundTables).sorted()
            error("Selected file is missing required tables: ${missing.joinToString()}")
        }
    }
}

private fun copyFileSync(source: File, destination: File) {
    FileInputStream(source).use { inputStream ->
        FileOutputStream(destination, false).use { outputStream ->
            inputStream.copyTo(outputStream)
            outputStream.fd.sync()
        }
    }
}

private fun deleteDatabaseSidecarFiles(dbPath: String) {
    File("$dbPath-wal").delete()
    File("$dbPath-shm").delete()
    File("$dbPath-journal").delete()
}

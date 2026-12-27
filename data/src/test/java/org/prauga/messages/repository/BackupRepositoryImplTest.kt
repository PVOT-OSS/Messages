/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import com.f2prateek.rx.preferences2.Preference
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations
import org.prauga.messages.util.Preferences
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class BackupRepositoryImplTest {

    @get:Rule val folder = TemporaryFolder()

    @Mock private lateinit var prefs: Preferences

    @Mock private lateinit var backupDirectory: Preference<Uri>

    @Mock private lateinit var canUseSubId: Preference<Boolean>

    @Mock private lateinit var syncRepo: SyncRepository

    private lateinit var repository: BackupRepositoryImpl

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        repository = BackupRepositoryImpl(context, moshi, prefs, syncRepo)
    }

    private fun backupFile(json: String): Uri =
        Uri.fromFile(folder.newFile("backup.json").apply { writeText(json) })

    private fun restore(uri: Uri): BackupRepository.Progress {
        repository.performRestore(uri)
        return repository.getRestoreProgress().blockingFirst()
    }

    @Test
    fun givenATruncatedBackup_whenRestoring_thenItFailsWithoutSyncing() {
        val progress = restore(backupFile("""{"messageCount":2,"messages":[{"type":1,"""))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Failed::class.java)
        assertThat((progress as BackupRepository.Progress.Failed).restore).isTrue()
        assertThat(progress.running).isFalse()
        verify(syncRepo, never()).syncMessages()
    }

    @Test
    fun givenAMissingBackup_whenRestoring_thenItFails() {
        val progress = restore(Uri.fromFile(File(folder.root, "missing.json")))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Failed::class.java)
        verify(syncRepo, never()).syncMessages()
    }

    @Test
    fun givenABackupWhereEveryMessageFails_whenRestoring_thenItFailsWithoutSyncing() {
        val progress = restore(backupFile("""{"messageCount":2,"messages":[null,null]}"""))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Failed::class.java)
        verify(syncRepo, never()).syncMessages()
    }

    @Test
    fun givenAnEmptyBackup_whenRestoring_thenItFinishesAfterSyncing() {
        val progress = restore(backupFile("""{"messageCount":0,"messages":[]}"""))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Finished::class.java)
        verify(syncRepo).syncMessages()
    }

    @Test
    fun givenStopWasTappedWhileIdle_whenRestoring_thenTheRestoreStillRuns() {
        `when`(canUseSubId.get()).thenReturn(false)
        `when`(prefs.canUseSubId).thenReturn(canUseSubId)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
            Telephony.Sms.CONTENT_URI.authority!!,
            SmsTestProvider(accept = true),
        )
        repository.stopRestore()

        val progress = restore(backupFile("""{"messageCount":1,"messages":[$MESSAGE]}"""))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Finished::class.java)
        verify(syncRepo).syncMessages()
    }

    @Test
    fun givenContentProviderRejectsInsert_whenRestoring_thenItFailsWithoutSyncing() {
        `when`(canUseSubId.get()).thenReturn(false)
        `when`(prefs.canUseSubId).thenReturn(canUseSubId)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
            Telephony.Sms.CONTENT_URI.authority!!,
            SmsTestProvider(accept = false),
        )

        val progress = restore(backupFile("""{"messageCount":1,"messages":[$MESSAGE]}"""))

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Failed::class.java)
        verify(syncRepo, never()).syncMessages()
    }

    private class SmsTestProvider(private val accept: Boolean) : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? =
            if (accept) Uri.withAppendedPath(uri, "1") else null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0
    }

    @Test
    fun givenNoBackupFolder_whenBackingUp_thenItFails() {
        `when`(backupDirectory.get()).thenReturn(Uri.EMPTY)
        `when`(prefs.backupDirectory).thenReturn(backupDirectory)

        repository.performBackup()
        val progress = repository.getBackupProgress().blockingFirst()

        assertThat(progress).isInstanceOf(BackupRepository.Progress.Failed::class.java)
        assertThat((progress as BackupRepository.Progress.Failed).restore).isFalse()
    }

    private companion object {
        const val MESSAGE =
            """{"type":1,"address":"+15550100001","date":1,"dateSent":1,"read":true,""" +
                """"status":-1,"body":"hi","protocol":0,"serviceCenter":null,""" +
                """"locked":false,"subId":0}"""
    }
}

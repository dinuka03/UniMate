package com.unimate.app.feature.transfer

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.ContextWrapper
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.FileProvider
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageAcceptanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @SdkSuppress(minSdkVersion = 29)
    @Test fun savingToFullDestinationReportsNoSpace() = runBlocking {
        val worker = HandlerThread("storage-acceptance").apply { start() }
        try {
            val storage = context.getSystemService(StorageManager::class.java)
            val provider = object : ContentProvider() {
                override fun onCreate() = true
                override fun getType(uri: Uri) = "application/octet-stream"
                override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                    selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
                override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                    storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_WRITE,
                        object : ProxyFileDescriptorCallback() {
                            override fun onGetSize() = 0L
                            override fun onWrite(offset: Long, size: Int, data: ByteArray): Int =
                                throw ErrnoException("write", OsConstants.ENOSPC)
                            override fun onRelease() = Unit
                        }, Handler(worker.looper))
            }
            val resolver = ContentResolver.wrap(provider)
            val destination = object : ContextWrapper(context) {
                override fun getContentResolver() = resolver
            }

            val failure = runCatching {
                saveDocument(destination, Uri.parse("content://storage-acceptance/full"), "Synthetic transfer".toByteArray())
            }.exceptionOrNull()
            assertTrue("Expected Android to report ENOSPC, received $failure",
                generateSequence(failure, Throwable::cause).any { it is ErrnoException && it.errno == OsConstants.ENOSPC })
        } finally {
            worker.quitSafely()
        }
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun revokedGrantBlocksPreviouslyAuthorizedExportRead() {
        val directory = File(context.cacheDir, "exports")
        check(directory.isDirectory || directory.mkdirs())
        val file = File.createTempFile("grant-fixture", ".csv", directory)
        val marker = "synthetic,report"
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            file.writeText(marker)
            context.grantUriPermission("com.android.shell", uri, read)
            assertEquals(marker, readAsGrantee(uri).trim())

            context.revokeUriPermission("com.android.shell", uri, read)
            val denied = readAsGrantee(uri)
            assertTrue(denied, "Permission Denial" in denied || "SecurityException" in denied)
            assertEquals(marker, file.readText())
        } finally {
            context.revokeUriPermission("com.android.shell", uri, read)
            file.delete()
        }
    }

    private fun readAsGrantee(uri: Uri): String {
        val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe("content read --uri $uri")
        stdin.close()
        return ParcelFileDescriptor.AutoCloseInputStream(stdout).bufferedReader().use { it.readText() } +
            ParcelFileDescriptor.AutoCloseInputStream(stderr).bufferedReader().use { it.readText() }
    }
}

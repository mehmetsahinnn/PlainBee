package com.plainbee.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.plainbee.app.AppModel
import com.plainbee.app.Route
import com.plainbee.app.WebPage
import com.plainbee.data.FileItem
import com.plainbee.data.NinovaError
import com.plainbee.data.Page
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FilesScreen(path: String, title: String) {
    val app = LocalApp.current
    PageScreen(Page.files(path), title, empty = Icons.Outlined.Folder to "Dosya yok", isEmpty = { it.isEmpty() }) { files ->
        section { files.forEach { fileRow(it, app) } }
    }
}

fun SectionScope.fileRow(file: FileItem, app: AppModel) = row({
    when (file.kind) {
        FileItem.Kind.FOLDER -> app.navigator.push(Route.Files(file.path, file.name))
        // Ninova links redirect to the real address, so they open in the in-app page.
        FileItem.Kind.LINK -> app.navigator.webPage = WebPage(file.path, file.name)
        FileItem.Kind.FILE -> app.downloads.start(file.path)
    }
}) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val icon = when {
            file.kind == FileItem.Kind.FOLDER -> Icons.Filled.Folder
            file.kind == FileItem.Kind.LINK -> Icons.Outlined.Link
            file.type == "pdf" -> Icons.Outlined.PictureAsPdf
            file.type == "zip" || file.type == "rar" -> Icons.Outlined.FolderZip
            else -> Icons.Outlined.Description
        }
        if (app.downloads.current == file.path) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Lines {
            Text(file.name, style = MaterialTheme.typography.bodyLarge)
            listOfNotNull(file.size.ifEmpty { null }, file.date?.date()).joinToString("  ").ifEmpty { null }?.let { Caption(it) }
        }
    }
}

/** Downloads one file at a time with the session and hands it to an app that can show it. */
class Downloads(private val app: AppModel) {
    /** The path being downloaded. */
    var current by mutableStateOf<String?>(null)
        private set

    /** A finished file waiting to be opened by the screen. */
    var finished by mutableStateOf<File?>(null)
    var error by mutableStateOf<String?>(null)

    fun start(path: String) {
        val source = app.store?.source
        if (current != null || source == null) return
        current = path
        app.scope.launch {
            try {
                finished = source.download(path)
            } catch (failure: Exception) {
                val reason = NinovaError.of(failure)
                if (reason == NinovaError.LoginRequired) app.requestLogin() else error = reason.message
            } finally {
                current = null
            }
        }
    }

    fun open(file: File, context: Context) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            // Nothing on the phone shows this type, but it can still be saved or sent somewhere.
            val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, file.name))
        }
    }
}

@Composable
fun DownloadErrorDialog(downloads: Downloads) {
    val message = downloads.error ?: return
    AlertDialog(
        { downloads.error = null }, confirmButton = { TextButton({ downloads.error = null }) { Text("Tamam") } },
        title = { Text("Dosya açılamadı") }, text = { Text(message) },
    )
}

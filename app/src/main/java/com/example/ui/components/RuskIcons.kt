package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.core.NetworkProtocol
import com.example.core.PathUtils
import com.example.core.StorageNode
import com.example.ui.theme.RuskInfoSlate
import com.example.ui.theme.RuskWarnAmber

fun iconForNode(node: StorageNode): ImageVector {
    if (node.isDirectory) return Icons.Filled.Folder
    return when {
        PathUtils.isImage(node) -> Icons.Outlined.Image
        PathUtils.isVideo(node) -> Icons.Outlined.VideoFile
        PathUtils.isAudio(node) -> Icons.Outlined.AudioFile
        PathUtils.isPdf(node) -> Icons.Outlined.PictureAsPdf
        PathUtils.isArchive(node.name) -> Icons.Outlined.FolderZip
        node.extension == "apk" -> Icons.Outlined.Android
        node.extension in setOf("kt", "kts", "java", "rs", "py", "js", "ts", "json", "xml", "sh", "sql", "html", "css", "c", "cpp", "go") ->
            Icons.Outlined.Code
        PathUtils.isTextLike(node) -> Icons.Outlined.Description
        else -> Icons.Outlined.InsertDriveFile
    }
}

@Composable
fun tintForNode(node: StorageNode): Color {
    if (node.isDirectory) return com.example.ui.theme.LocalFolderColor.current
    return when {
        PathUtils.isArchive(node.name) -> RuskWarnAmber
        PathUtils.isImage(node) || PathUtils.isVideo(node) || PathUtils.isAudio(node) -> RuskInfoSlate
        PathUtils.isPdf(node) -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun protocolShortLabel(protocol: NetworkProtocol): String = when (protocol) {
    NetworkProtocol.SMB -> "SMB"
    NetworkProtocol.SFTP -> "SFTP"
    NetworkProtocol.WEBDAV_HTTPS -> "DAVS"
    NetworkProtocol.WEBDAV_HTTP -> "DAV"
    NetworkProtocol.FTPS -> "FTPS"
    NetworkProtocol.FTP -> "FTP"
}

fun storageIconForProtocol(): ImageVector = Icons.Outlined.Storage
fun archiveIcon(): ImageVector = Icons.Outlined.Archive

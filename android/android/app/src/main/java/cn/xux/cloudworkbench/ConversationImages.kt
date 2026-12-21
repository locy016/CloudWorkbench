package cn.xux.cloudworkbench

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class ConversationImage(val mime: String, val bytes: ByteArray)

internal data class ConversationImageLink(val messageId: String, val target: String) {
    val fileName: String get() = Uri.decode(target).substringAfterLast('/')

    companion object {
        val Saver = listSaver<ConversationImageLink?, String>(
            save = { if (it == null) emptyList() else listOf(it.messageId, it.target) },
            restore = { if (it.size == 2) ConversationImageLink(it[0], it[1]) else null }
        )
    }
}

private val imageMarkdown = Regex("""!?\[([^\[\]\r\n]*)\]\([ \t]*(?:<([^<>\r\n]+)>|([^\s<>()]+))[ \t]*\)""")
private val imageExtension = Regex("""\.(png|jpe?g|webp)$""", RegexOption.IGNORE_CASE)
private val invalidImagePath = Regex("""[:\\?#\p{Cc}]""")

internal fun conversationImageLinks(text: String, messageId: String, open: (ConversationImageLink) -> Unit) =
    buildAnnotatedString {
        val styles = TextLinkStyles(style = SpanStyle(color = Accent, textDecoration = TextDecoration.Underline))
        var position = 0
        imageMarkdown.findAll(text).forEach { match ->
            val target = match.groups[2]?.value ?: match.groupValues[3]
            val path = Uri.decode(if (target.startsWith("sandbox:/")) target.removePrefix("sandbox:") else target)
            if (target.length > 2048 || path.startsWith("//") || invalidImagePath.containsMatchIn(path) ||
                ".." in path.split('/') || !imageExtension.containsMatchIn(path)) return@forEach
            val link = ConversationImageLink(messageId, target)
            append(text.substring(position, match.range.first))
            withLink(LinkAnnotation.Clickable(tag = target, styles = styles, linkInteractionListener = { open(link) })) {
                append(match.groupValues[1].ifBlank { link.fileName })
            }
            position = match.range.last + 1
        }
        append(text.substring(position))
    }

private data class ImagePreview(val original: ConversationImage, val bitmap: ImageBitmap)

internal fun decodeConversationImage(bytes: ByteArray): ImageBitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth < 1 || options.outHeight < 1) throw IOException("无法预览此图片，文件可能已损坏")
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        ?: throw IOException("无法预览此图片，文件可能已损坏")
}

internal fun saveConversationImage(resolver: ContentResolver, destination: Uri, bytes: ByteArray) {
    val output = resolver.openOutputStream(destination, "wt") ?: throw IOException("无法打开保存位置")
    output.use { it.write(bytes) }
}

@Composable
internal fun ConversationImageDialog(
    fileName: String,
    load: suspend () -> ConversationImage,
    close: () -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    var result by remember { mutableStateOf<Result<ImagePreview>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var saveMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val preview = result?.getOrNull()
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(preview?.original?.mime ?: "image/*")
    ) { uri -> if (uri != null) destination = uri.toString() }

    LaunchedEffect(retry) {
        result = null
        try {
            val image = load()
            result = Result.success(withContext(Dispatchers.IO) { ImagePreview(image, decodeConversationImage(image.bytes)) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            destination = null
            result = Result.failure(error)
        }
    }
    LaunchedEffect(destination, preview) {
        val selected = destination ?: return@LaunchedEffect
        val image = preview ?: return@LaunchedEffect
        saveMessage = null
        try {
            withContext(Dispatchers.IO) { saveConversationImage(resolver, Uri.parse(selected), image.original.bytes) }
            saveMessage = "已保存图片"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            saveMessage = "保存失败，请重新选择保存位置"
        }
        destination = null
    }

    AlertDialog(
        onDismissRequest = { if (destination == null) close() },
        title = { Text(fileName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    preview != null -> Image(
                        bitmap = preview.bitmap, contentDescription = "图片预览",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).testTag("conversationImagePreview"),
                        contentScale = ContentScale.Fit
                    )
                    result == null -> {
                        CircularProgressIndicator()
                        Text("正在读取图片…")
                    }
                    else -> Text(result?.exceptionOrNull()?.message ?: "无法读取会话图片")
                }
                (if (destination != null && preview != null) "正在保存…" else saveMessage)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = { TextButton(onClick = close, enabled = destination == null) { Text("关闭") } },
        confirmButton = {
            if (result?.isFailure == true) TextButton(onClick = { retry++ }) { Text("重试") }
            else TextButton(
                onClick = {
                    try {
                        picker.launch(fileName)
                    } catch (_: Exception) {
                        saveMessage = "无法打开系统保存窗口"
                    }
                },
                enabled = preview != null && destination == null,
                modifier = Modifier.testTag("downloadConversationImage")
            ) { Text("下载") }
        }
    )
}

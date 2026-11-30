package dev.vantara.fordservicebook.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun GuideScreen(nav: NavHostController, id: String) {
    val guide = remember(id) { app.guides.get(id) } ?: run { Message("Guide not found."); return }
    val context = LocalContext.current
    val file by produceState<Result<File>?>(null, id) { value = withContext(Dispatchers.IO) { runCatching { app.guides.file(guide) } } }
    Scaffold(topBar = {
        Bar(guide.title, guide.category, onBack = { nav.popBackStack() }) {
            if (guide.video.isNotBlank()) IconButton(onClick = { open(context, guide.video) }) { Icon(Icons.Default.OndemandVideo, "Watch the video") }
            file?.getOrNull()?.let { f ->
                IconButton(onClick = { print(context, f, guide.title) }) { Icon(Icons.Default.Print, "Print or save as PDF") }
                IconButton(onClick = { share(context, f, guide.title) }) { Icon(Icons.Default.Share, "Share") }
            }
        }
    }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (val f = file) {
                null -> Spinner()
                else -> f.fold({ PdfPages(it) }, { Message("Couldn’t open this guide: ${it.message}") })
            }
        }
    }
}

@Composable
fun DocScreen(nav: NavHostController, id: String) {
    val doc = app.docs.value.firstOrNull { it.id == id } ?: run { Message("Document not found."); return }
    val context = LocalContext.current
    val file = remember(id) { app.docs.file(doc) }
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        Bar(doc.title, onBack = { nav.popBackStack() }) {
            IconButton(onClick = { print(context, file, doc.title) }) { Icon(Icons.Default.Print, "Print") }
            IconButton(onClick = { share(context, file, doc.title) }) { Icon(Icons.Default.Share, "Share") }
            IconButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, "Delete") }
        }
    }) { pad -> Box(Modifier.fillMaxSize().padding(pad)) { PdfPages(file) } }
    if (confirm) Confirm("Delete ${doc.title}?", "This removes the app’s copy. The original file isn’t touched.", "Delete", onYes = {
        app.docs.remove(id); nav.popBackStack()
    }) { confirm = false }
}

/** Shows every page of a PDF, rendered on the phone. Pinch to zoom. */
@Composable
fun PdfPages(file: File) {
    val holder = remember(file) { PdfHolder(file) }
    DisposableEffect(holder) { onDispose { holder.close() } }
    if (holder.error != null) { Message("Couldn’t open this PDF: ${holder.error}"); return }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    val list = rememberLazyListState()
    LazyColumn(
        state = list,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().background(Color(0xFF808080))
            .pointerInput(Unit) {
                // Two fingers zoom and pan; one finger is left alone so the pages still scroll.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                            val limit = size.width * (scale - 1) / 2
                            offsetX = if (scale == 1f) 0f else (offsetX + event.calculatePan().x).coerceIn(-limit, limit)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX),
    ) {
        items(holder.pageCount) { i -> PdfPage(holder, i) }
    }
}

@Composable
private fun PdfPage(holder: PdfHolder, index: Int) {
    val ratio = remember(index) { holder.ratio(index) }
    var bitmap by remember(index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index) { bitmap = holder.render(index, 1400) }
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.White), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b == null) CircularProgressIndicator()
        else Image(b.asImageBitmap(), "Page ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}

/** Keeps one PdfRenderer open; it can only render one page at a time, hence the lock. */
private class PdfHolder(file: File) {
    private val lock = Mutex()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    var error: String? = null
    val pageCount: Int

    init {
        pageCount = try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd!!)
            renderer!!.pageCount
        } catch (e: Exception) { error = e.message ?: "unreadable file"; 0 }
    }

    fun ratio(i: Int): Float = synchronized(this) {
        renderer?.openPage(i)?.use { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 0.707f
    }

    suspend fun render(i: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            synchronized(this@PdfHolder) {
                val r = renderer ?: return@withContext null
                r.openPage(i).use { page ->
                    val h = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(AColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }

    fun close() = synchronized(this) {
        try { renderer?.close(); pfd?.close() } catch (_: Exception) {}
        renderer = null
    }
}

fun open(context: Context, url: String) {
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
}

fun share(context: Context, file: File, title: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title))
}

/** Sends a PDF to the system print dialog (which also offers "Save as PDF"). */
fun print(context: Context, file: File, title: String) {
    val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
    pm.print(title, object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
            if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
            cb.onLayoutFinished(PrintDocumentInfo.Builder("$title.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
        }
        override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, cancel: CancellationSignal?, cb: WriteResultCallback) {
            try {
                file.inputStream().use { input -> FileOutputStream(dest.fileDescriptor).use { input.copyTo(it) } }
                cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) { cb.onWriteFailed(e.message) }
        }
    }, null)
}

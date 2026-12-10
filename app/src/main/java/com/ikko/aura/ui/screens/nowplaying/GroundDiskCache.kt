package com.ikko.aura.ui.screens.nowplaying

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Les fonds du lecteur déjà faits, gardés sur le disque : un album déjà vu n'est plus refait (~70 ms d'un cœur) mais relu. Les pixels sont
 * écrits tels quels et relus tels quels : le même fond au pixel près. La clé tient l'album, la taille de l'écran, une empreinte des pixels de
 * la pochette (une pochette changée n'est pas servie périmée) et [VERSION] (à changer avec toute retouche de la fabrication).
 * Dans le cache de l'appli : Android peut le vider s'il manque de place ; au-delà de [MAX_BYTES], les plus anciens partent.
 */
internal object GroundDiskCache {
    /** À augmenter à chaque changement de bakeGroundWithBlurred ou de GroundFrost : les fonds d'avant ne servent plus. */
    const val VERSION = 1
    const val MAX_BYTES = 250L * 1024 * 1024
    private const val MAGIC = 0x57475244 // "WGRD"
    private const val HEADER = 6 * 4

    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "Wisp.groundDisk").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

    private fun dir(context: Context): File = File(context.cacheDir, "grounds")

    /** The file name of an album's ground for this screen and this cover. */
    fun keyOf(album: String, width: Int, height: Int, cover: Bitmap): String =
        "${album.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${width}x${height}_${coverSignature(cover)}_v$VERSION"

    /** A fingerprint of the cover's pixels: 64 rows, one pixel in 8 across, and its size, hashed (FNV-1a, 64 bits). */
    internal fun coverSignature(cover: Bitmap): String {
        var h = -0x340d631b7bdddcdbL
        fun mix(v: Int) { h = (h xor (v.toLong() and 0xFFFFFFFFL)) * 0x100000001b3L }
        mix(cover.width); mix(cover.height)
        val row = IntArray(cover.width)
        val rows = minOf(64, cover.height)
        for (i in 0 until rows) {
            val y = (i.toLong() * cover.height / rows).toInt()
            cover.getPixels(row, 0, cover.width, 0, y, cover.width, 1)
            var x = 0
            while (x < row.size) { mix(row[x]); x += 8 }
        }
        return java.lang.Long.toHexString(h)
    }

    /** The ground and its blurred twin, if this one was kept; null otherwise (or if the file is not whole). */
    fun read(context: Context, key: String): Pair<Bitmap, Bitmap?>? {
        val file = File(dir(context), key)
        if (!file.isFile) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val channel = raf.channel
                val head = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN)
                channel.read(head, 0)
                head.flip()
                if (head.int != MAGIC || head.int != VERSION) return null
                val w = head.int; val h = head.int; val tw = head.int; val th = head.int
                val mainBytes = w.toLong() * h * 4
                val twinBytes = tw.toLong() * th * 4
                if (w <= 0 || h <= 0 || raf.length() != HEADER + mainBytes + twinBytes) return null
                val buffer = ByteBuffer.allocateDirect((mainBytes + twinBytes).toInt())
                var at = HEADER.toLong()
                while (buffer.hasRemaining()) { val n = channel.read(buffer, at); if (n <= 0) return null; at += n }
                buffer.flip()
                val baked = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                buffer.limit(mainBytes.toInt())
                baked.copyPixelsFromBuffer(buffer)
                val twin = if (tw > 0 && th > 0) {
                    buffer.limit((mainBytes + twinBytes).toInt()); buffer.position(mainBytes.toInt())
                    Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(buffer) }
                } else null
                file.setLastModified(System.currentTimeMillis())
                baked to twin
            }
        }.getOrNull()
    }

    /** Keeps the ground (in the background, at the lowest priority), then gives up the oldest beyond [MAX_BYTES]. */
    fun writeLater(context: Context, key: String, baked: Bitmap, twin: Bitmap?) {
        val appContext = context.applicationContext
        writer.execute {
            runCatching {
                val folder = dir(appContext).apply { mkdirs() }
                val target = File(folder, key)
                if (target.isFile) return@runCatching
                val tw = twin?.width ?: 0
                val th = twin?.height ?: 0
                val buffer = ByteBuffer.allocateDirect(HEADER + baked.byteCount + (twin?.byteCount ?: 0)).order(ByteOrder.LITTLE_ENDIAN)
                buffer.putInt(MAGIC).putInt(VERSION).putInt(baked.width).putInt(baked.height).putInt(tw).putInt(th)
                baked.copyPixelsToBuffer(buffer)
                twin?.copyPixelsToBuffer(buffer)
                buffer.flip()
                val temp = File(folder, "$key.tmp")
                RandomAccessFile(temp, "rw").use { raf ->
                    raf.setLength(0)
                    while (buffer.hasRemaining()) raf.channel.write(buffer)
                }
                if (!temp.renameTo(target)) temp.delete()
                trim(folder)
            }
        }
    }

    private fun trim(folder: File) {
        val files = folder.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES * 9 / 10) break
            total -= f.length()
            f.delete()
        }
    }
}

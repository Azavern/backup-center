package id.azavern.backupcenter

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt

internal class AccountPhotos(private val resolver: ContentResolver) {
    fun local(value: String): String = accountAttempt(R.string.profile_photo_error) {
        val uri = value.toUri()
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        checkNotNull(resolver.openInputStream(uri)).use { it.thumbnail() }
    }

    fun remote(link: String): String = accountAttempt(R.string.profile_download_error) {
        val source = profilePhotoUrl(link)
        val connection = source.toURL().openConnection() as HttpsURLConnection
        try {
            // The URL is supplied by Drive. Never send an account token to the photo host.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.useCaches = false
            if (connection.responseCode != 200) {
                connection.errorStream?.close()
                throw Problem(R.string.profile_download_error)
            }
            require(connection.contentLengthLong <= MAX_BYTES)
            connection.inputStream.use { it.thumbnail() }
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.thumbnail(): String {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(boundedImageBytes(MAX_BYTES)))
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val short = minOf(width, height)
            require(short > 0 && maxOf(width, height) <= MAX_SIDE && maxOf(width, height) <= short * 32)
            val scale = minOf(1.0, EDGE.toDouble() / short)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((width * scale).roundToInt(), (height * scale).roundToInt())
        }
        try {
            val side = minOf(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            try {
                val bytes = ByteArrayOutputStream()
                check(square.compress(Bitmap.CompressFormat.JPEG, 85, bytes))
                return Base64.getEncoder().encodeToString(bytes.toByteArray())
            } finally {
                if (square !== decoded) square.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    private companion object {
        const val EDGE = 160
        const val MAX_SIDE = 16_384
        const val MAX_BYTES = 12 * 1024 * 1024
    }
}

internal fun profilePhotoUrl(link: String): URI {
    val source = URI(link)
    val host = source.host?.lowercase() ?: throw IllegalArgumentException()
    require(source.scheme == "https" && source.userInfo == null && source.port in listOf(-1, 443))
    require(host.endsWith(".googleusercontent.com") || host.endsWith(".ggpht.com"))
    return source
}

internal fun InputStream.boundedImageBytes(limit: Int): ByteArray {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count == -1) break
        require(count > 0 && bytes.size() + count <= limit)
        bytes.write(buffer, 0, count)
    }
    require(bytes.size() > 0)
    return bytes.toByteArray()
}

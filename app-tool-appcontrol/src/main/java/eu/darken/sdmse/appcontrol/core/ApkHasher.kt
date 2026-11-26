package eu.darken.sdmse.appcontrol.core

import dagger.Reusable
import eu.darken.sdmse.common.compression.Zipper
import eu.darken.sdmse.common.coroutine.DispatcherProvider
import eu.darken.sdmse.common.files.APath
import eu.darken.sdmse.common.files.local.LocalPath
import eu.darken.sdmse.common.hashing.Hasher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.BufferedSource
import okio.ByteString.Companion.toByteString
import okio.buffer
import okio.source
import java.security.MessageDigest
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * SHA-256 of [source], chunk by chunk, checking [context] before each one.
 *
 * Like [eu.darken.sdmse.appcontrol.core.export.copyChunked], the read is blocking, so a cancelled
 * caller would otherwise keep reading until the whole APK is through.
 */
internal fun sha256Chunked(source: BufferedSource, context: CoroutineContext): Hasher.Result {
    val digest = MessageDigest.getInstance(Hasher.Type.SHA256.code)
    val buffer = ByteArray(Zipper.BUFFER)
    while (true) {
        context.ensureActive()
        val read = source.read(buffer, 0, buffer.size)
        if (read == -1) break
        digest.update(buffer, 0, read)
    }
    return Hasher.Result(Hasher.Type.SHA256, digest.digest().toByteString())
}

@Reusable
class ApkHasher @Inject constructor(
    private val dispatcherProvider: DispatcherProvider,
) {

    suspend fun sha256(path: APath): Hasher.Result {
        require(path is LocalPath) { "Only local paths can be hashed: $path" }
        return withContext(dispatcherProvider.IO) {
            path.file.source().buffer().use { sha256Chunked(it, coroutineContext) }
        }
    }
}

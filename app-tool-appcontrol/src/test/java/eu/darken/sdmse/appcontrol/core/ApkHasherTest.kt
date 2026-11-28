package eu.darken.sdmse.appcontrol.core

import eu.darken.sdmse.common.compression.Zipper
import eu.darken.sdmse.common.files.APath
import eu.darken.sdmse.common.files.GatewaySwitch
import eu.darken.sdmse.common.files.RawPath
import eu.darken.sdmse.common.files.local.LocalPath
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import okio.Buffer
import okio.FileSystem
import okio.ForwardingSource
import okio.Path.Companion.toOkioPath
import okio.buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.TestDispatcherProvider
import testhelpers.coroutine.runTest2
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ApkHasherTest : BaseTest() {

    private val chunk = Zipper.BUFFER
    private val testDir = File(IO_TEST_BASEDIR, "apk-hasher")
    private val unreadable = mutableSetOf<String>()

    private val gatewaySwitch: GatewaySwitch = mockk<GatewaySwitch>().apply {
        coEvery { file(any(), any()) } answers {
            val path = firstArg<APath>().path
            if (path in unreadable) throw IOException("Permission denied: $path")
            FileSystem.SYSTEM.openReadOnly(File(path).toOkioPath())
        }
    }

    private val hasher = ApkHasher(TestDispatcherProvider(), gatewaySwitch)

    @AfterEach
    fun tearDown() {
        testDir.deleteRecursively()
    }

    @Test
    fun `the digest is the lowercase hex SHA-256`() {
        sha256Chunked(Buffer().writeUtf8("abc"), Job()).format() shouldBe SHA256_ABC
    }

    @Test
    fun `empty input has the SHA-256 of nothing`() {
        sha256Chunked(Buffer(), Job()).format() shouldBe SHA256_EMPTY
    }

    @Test
    fun `input over several chunks is hashed whole`() {
        val data = ByteArray(chunk * 3 + 1) { it.toByte() }
        val expected = MessageDigest.getInstance("SHA-256").digest(data)

        sha256Chunked(Buffer().write(data), Job()).hash.toByteArray() shouldBe expected
    }

    @Test
    fun `hashing stops after the chunk that was in flight`() {
        val job = Job()
        var reads = 0
        val upstream = Buffer().write(ByteArray(chunk * 3))
        val source = object : ForwardingSource(upstream) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                reads++
                job.cancel()
                return super.read(sink, byteCount)
            }
        }

        shouldThrow<CancellationException> { sha256Chunked(source.buffer(), job) }

        reads shouldBe 1
    }

    @Test
    fun `a local file is hashed`() = runTest2 {
        testDir.mkdirs()
        val file = File(testDir, "base.apk").apply { writeText("abc") }

        hasher.sha256(LocalPath.build(file)).format() shouldBe SHA256_ABC
    }

    @Test
    fun `a path that is not local is hashed through the gateway`() = runTest2 {
        testDir.mkdirs()
        val file = File(testDir, "base.apk").apply { writeText("abc") }

        hasher.sha256(RawPath.build(file.path)).format() shouldBe SHA256_ABC
    }

    @Test
    fun `a file the gateway cannot open fails the hash`() = runTest2 {
        val path = File(testDir, "base.apk").path
        unreadable.add(path)

        shouldThrow<IOException> {
            hasher.sha256(RawPath.build(path))
        }
    }

    companion object {
        private const val SHA256_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        private const val SHA256_EMPTY = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    }
}

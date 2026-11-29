package io.github.lswlc33.maibms.data

import okio.FileHandle
import okio.FileMetadata
import okio.FileSystem
import okio.Path
import okio.Sink
import okio.Source

/**
 * Browser preview logs stay in BmsLog's memory ring. No host disk access is claimed.
 * Keep LogFileStore.setDir(null) at startup; its existing IO guards also handle
 * accidental use of this filesystem. Log downloads use the browser exporter.
 */
internal actual val platformFileSystem: FileSystem = UnsupportedBrowserFileSystem

private object UnsupportedBrowserFileSystem : FileSystem() {
    private fun unsupported(): Nothing =
        throw UnsupportedOperationException("Browser preview has no filesystem; logs are kept in memory only")

    override fun canonicalize(path: Path): Path = unsupported()
    override fun metadataOrNull(path: Path): FileMetadata? = null
    override fun list(dir: Path): List<Path> = emptyList()
    override fun listOrNull(dir: Path): List<Path>? = null
    override fun openReadOnly(file: Path): FileHandle = unsupported()
    override fun openReadWrite(file: Path, mustCreate: Boolean, mustExist: Boolean): FileHandle = unsupported()
    override fun source(file: Path): Source = unsupported()
    override fun sink(file: Path, mustCreate: Boolean): Sink = unsupported()
    override fun appendingSink(file: Path, mustExist: Boolean): Sink = unsupported()
    override fun createDirectory(dir: Path, mustCreate: Boolean): Unit = unsupported()
    override fun atomicMove(source: Path, target: Path): Unit = unsupported()
    override fun delete(path: Path, mustExist: Boolean): Unit = unsupported()
    override fun createSymlink(source: Path, target: Path): Unit = unsupported()
}

import go.archive.tar.newReader
import go.archive.tar.TypeDir
import go.archive.tar.TypeReg
import go.archive.tar.TypeSymlink
import go.archive.zip.openReader
import go.io.copy
import go.io.eof
import go.errors.`is`
import go.os.O_CREATE
import go.os.O_TRUNC
import go.os.O_WRONLY
import go.os.chmod
import go.os.openFile
import go.os.open
import go.os.symlink
import go.path.filepath.clean
import go.path.filepath.dir
import go.path.filepath.join
import go.path.filepath.rel
import go.path.filepath.fromSlash

/** The path of the archive entry [name] below [root], or an error when it would land outside (`..`, an absolute name): an archive is untrusted input. */
private fun entryPath(root: String, name: String): String {
    val target = join(root, fromSlash(name))
    val r = rel(root, target)
    if (r == ".." || r.startsWith(".." + "/") || r.startsWith(".." + "\\") || clean(name).startsWith("/")) throw GoktException("the archive has an entry that leaves the target directory: $name")
    return target
}

private fun writeEntry(target: String, src: go.io.Reader, mode: go.io.fs.FileMode) {
    ensureDir(parentOf(target))
    val out = openFile(target, O_WRONLY or O_CREATE or O_TRUNC, mode)!!
    try {
        copy(out, src)
    } finally {
        out.close()
    }
    chmod(target, mode) // the header's permission bits, whatever the umask took off the create
}

/** Extracts the `.tar.gz` [archive] into [root] (entries below directories that do not exist yet are created); a symlink must stay inside [root]. */
fun extractTarGz(archive: String, root: String) {
    val f = open(archive)!!
    try {
        val gz = go.compress.gzip.newReader(f)!!
        val tr = go.archive.tar.newReader(gz)!!
        while (true) {
            val h = try {
                tr.next()
            } catch (e: GoError) {
                if (`is`(e, eof)) break
                throw GoktException("the archive $archive is damaged: ${e.message}")
            }!!
            val target = entryPath(root, h.name)
            val kind = h.typeflag.toInt()
            if (kind == TypeDir) {
                ensureDir(target)
            } else if (kind == TypeReg) {
                writeEntry(target, tr, h.fileInfo()!!.mode())
            } else if (kind == TypeSymlink) {
                val resolved = join(parentOf(target), fromSlash(h.linkname))
                val r = rel(root, resolved)
                if (r == ".." || r.startsWith(".." + "/") || r.startsWith(".." + "\\") || h.linkname.startsWith("/")) throw GoktException("the archive has a symlink that leaves the target directory: ${h.name} -> ${h.linkname}")
                ensureDir(parentOf(target))
                symlink(h.linkname, target)
            }
        }
    } finally {
        f.close()
    }
}

/** Extracts the `.zip` [archive] into [root] (the JDK of Windows). */
fun extractZip(archive: String, root: String) {
    val z = openReader(archive)!!
    try {
        for (entry in z.file) {
            val zf = entry
            val target = entryPath(root, zf.name)
            if (zf.fileInfo()!!.isDir()) {
                ensureDir(target)
            } else {
                val rc = zf.open()!!
                try {
                    writeEntry(target, rc, zf.mode())
                } finally {
                    rc.close()
                }
            }
        }
    } finally {
        z.close()
    }
}

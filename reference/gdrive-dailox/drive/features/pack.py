"""Write a ZIP for the interactive quarterly feature from checked local files."""

import os
import shutil
import stat
import sys
import zipfile
from pathlib import Path


def create_zip(source: Path, output: Path) -> None:
    staging = output.with_suffix(".partial")
    fd = os.open(staging, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(fd, "wb") as stream, zipfile.ZipFile(stream, "w", compression=zipfile.ZIP_STORED) as archive:
        def walk(directory: Path) -> None:
            arcname = directory.relative_to(source.parent).as_posix()
            if not stat.S_ISDIR(directory.lstat().st_mode):
                raise ValueError("source directory changed")
            archive.write(directory, arcname)
            for entry in sorted(directory.iterdir()):
                info = entry.lstat()
                if stat.S_ISDIR(info.st_mode):
                    walk(entry)
                elif stat.S_ISREG(info.st_mode):
                    file_fd = os.open(entry, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
                    with os.fdopen(file_fd, "rb") as file:
                        before = os.fstat(file.fileno())
                        if not stat.S_ISREG(before.st_mode) or (before.st_dev, before.st_ino) != (info.st_dev, info.st_ino):
                            raise ValueError("source file changed")
                        filename = entry.relative_to(source.parent).as_posix()
                        member = zipfile.ZipInfo.from_file(entry, filename, strict_timestamps=False)
                        with archive.open(member, "w", force_zip64=True) as target:
                            shutil.copyfileobj(file, target)
                        after = os.fstat(file.fileno())
                        if (before.st_size, before.st_mtime_ns) != (after.st_size, after.st_mtime_ns):
                            raise ValueError("source file changed")
        walk(source)
    os.replace(staging, output)


if __name__ == "__main__":
    create_zip(Path(sys.argv[1]), Path(sys.argv[2]))

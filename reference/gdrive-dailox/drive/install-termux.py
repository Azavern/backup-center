"""Install the tested portable drive tree in Termux private home."""
import hashlib
import fcntl
import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import sys
import tempfile
from datetime import datetime, timedelta, timezone

home = Path.home()
work = home / ".gdrive-dailox-install"
status_path = work / "status.json"
release = work / "program"
original = home / "storage/shared/Download/termux/gdrive"
destination = home / "gdrive-dailox"


def write_status(data):
    with tempfile.NamedTemporaryFile(mode="w", dir=work, delete=False) as output:
        tmp = Path(output.name)
        json.dump(data, output)
    tmp.replace(status_path)


def sha(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest() if hasattr(hashlib, "file_digest") else hash_stream(source)


def hash_stream(source):
    algorithm = hashlib.sha256()
    for part in iter(lambda: source.read(1024 * 1024), b""):
        algorithm.update(part)
    return algorithm.hexdigest()


def copy_original(src, dst):
    info = src.lstat()
    if stat.S_ISLNK(info.st_mode):
        link = os.readlink(src)
        if os.path.lexists(dst):
            if not dst.is_symlink() or os.readlink(dst) != link:
                raise ValueError("salinan symlink lama berbeda")
        else:
            dst.symlink_to(link)
    elif stat.S_ISDIR(info.st_mode):
        dst.mkdir(mode=0o700, exist_ok=True)
        if dst.is_symlink():
            raise ValueError("tujuan backup bukan direktori biasa")
        for child in sorted(src.iterdir()):
            copy_original(child, dst / child.name)
    elif stat.S_ISREG(info.st_mode):
        if not os.path.lexists(dst):
            with tempfile.NamedTemporaryFile(dir=dst.parent, prefix=".copy-", delete=False) as output:
                tmp = Path(output.name)
                try:
                    with src.open("rb") as source:
                        shutil.copyfileobj(source, output)
                    output.flush()
                    if src.stat().st_size != output.tell() or sha(src) != sha(tmp):
                        raise ValueError("file asal berubah selama salinan")
                    os.utime(tmp, ns=(info.st_atime_ns, info.st_mtime_ns))
                    if os.path.lexists(dst):
                        raise ValueError("salinan cadangan muncul saat penyalinan")
                    tmp.rename(dst)
                finally:
                    tmp.unlink(missing_ok=True)
        if dst.is_symlink() or not dst.is_file() or sha(src) != sha(dst):
            raise ValueError("salinan lama berbeda dari sumber; hentikan untuk pemeriksaan")
    else:
        raise ValueError("ada objek khusus dalam folder uploader asli")


def run(args, directory, *, env=None, report=None):
    result = subprocess.run(args, cwd=directory, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, check=False)
    if result.returncode:
        if report:
            raise ValueError(report)
        raise ValueError("salah satu tes Termux gagal")
    return result.stdout.decode("utf-8", "replace")


def finish(state):
    print("Backup asli HP " + state["backup"])
    print("Instalasi HP " + str(destination))
    print("Tes Termux lulus untuk daftar akun, bantuan, error spesifik, pemilih akun, dan fixture fitur.")


def main():
    os.umask(0o077)
    if status_path.exists():
        state = json.loads(status_path.read_text())
    else:
        stamp = datetime.now(timezone(timedelta(hours=8))).strftime("%Y%m%d-%H%M%S")
        state = {"phase": "backup-asli", "backup": str(home / ("gdrive-original-" + stamp))}
        if os.path.lexists(state["backup"]):
            raise ValueError("path backup asli yang baru sudah ada")
        write_status(state)
    if destination.is_dir() and not destination.is_symlink():
        installed = destination / ".installation.json"
        if installed.is_file() and json.loads(installed.read_text()).get("backup") == state["backup"]:
            state["phase"] = "selesai"
            write_status(state)
            finish(state)
            return
        raise ValueError("direktori versi baru sudah ada dan statusnya tidak cocok")
    if state["phase"] == "backup-asli":
        backup = Path(state["backup"])
        if backup.parent != home or not backup.name.startswith("gdrive-original-") or backup.is_symlink():
            raise ValueError("path backup asli tidak sah")
        copy_original(original, backup)
        state["phase"] = "kode-siap"
        write_status(state)
    if state["phase"] == "kode-siap":
        run(["npm", "ci", "--omit=dev", "--ignore-scripts", "--no-audit", "--no-fund",
             "--userconfig", "/dev/null", "--globalconfig", str(work / "no-global-npmrc")],
            release / "drive/core", report="npm ci di Termux gagal")
        state["phase"] = "dependensi-siap"
        write_status(state)
    env = dict(os.environ, DAILOX_DRIVE_HOME=str(release / "accounts"))
    if state["phase"] == "dependensi-siap":
        run(["node", "drive/bootstrap.mjs", state["backup"], str(release / "accounts")], release, env=env,
            report="verifikasi email tiga pasangan di Termux gagal")
        state["phase"] = "akun-siap"
        write_status(state)
    if state["phase"] != "akun-siap":
        raise ValueError("checkpoint instalasi belum dapat dilanjutkan")
    accounts = run(["node", "drive/cli.mjs", "accounts"], release, env=env)
    if not all(name in accounts for name in ("Lataveash", "Azavel", "Iben")) or "(default)" not in accounts:
        raise ValueError("daftar akun Termux tidak sesuai")
    for account in ("Lataveash", "Azavel", "Iben"):
        run(["node", "drive/cli.mjs", "select", account], release, env=env)
    for command in ("accounts", "select", "default", "add-account", "upload", "browse",
                    "renamer", "cloner", "anime-manager", "upload-folder", "sync", "quarterly", "config", "jobs"):
        help_text = run(["node", "drive/cli.mjs", command, "--help"], release, env=env)
        if command not in help_text or "Contoh:" not in help_text:
            raise ValueError("bantuan Termux tidak spesifik")
    for test in ("drive/cli.test.mjs", "drive/core/fixture.test.mjs", "drive/features/features.test.mjs"):
        run(["node", test], release, env=env)
    launcher = release / "gdrive"
    with launcher.open("w", encoding="utf-8") as output:
        output.write('#!/data/data/com.termux/files/usr/bin/sh\n'
                     'base=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd) || exit 1\n'
                     'export DAILOX_DRIVE_HOME="$base/accounts"\n'
                     'exec node "$base/drive/cli.mjs" "$@"\n')
    launcher.chmod(0o700)
    (release / ".installation.json").write_text(json.dumps({"backup": state["backup"]}))
    if os.path.lexists(destination):
        raise ValueError("tujuan instalasi muncul saat proses berjalan")
    release.rename(destination)
    state["phase"] = "selesai"
    write_status(state)
    finish(state)


if __name__ == "__main__":
    try:
        os.umask(0o077)
        with (work / "install.lock").open("ab") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            main()
    except Exception as error:
        print("Pemasangan HP berhenti: " + (str(error) if isinstance(error, ValueError) else type(error).__name__), file=sys.stderr)
        raise SystemExit(1) from None

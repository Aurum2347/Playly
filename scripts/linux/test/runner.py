#!/usr/bin/env python3
"""
Smoke/E2E-тест пакета Playly в чистом контейнере дистрибутива. Запускает scripts/test-linux.mjs
(через entry.sh: пользователь tester, своя сессия D-Bus). Результаты — в /results:
result.json (каждая проверка: pass / fail / skip и подробности) и логи.

Порядок: установка -> запуск без WebDriver (живёт, окно, трей, второй экземпляр) -> WebDriver
(UI и IPC, звук, MPRIS, языки) -> удаление. WebKitWebDriver ставится только после проверки
зависимостей пакета: иначе он подтянул бы WebKitGTK и скрыл бы недостающую зависимость.
"""
import glob
import json
import math
import os
import re
import shutil
import signal
import subprocess
import sys
import time
import traceback
from array import array

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from webdriver import WDError, WebDriver  # noqa: E402

HARNESS = os.path.dirname(os.path.abspath(__file__))
R = "/results"
HOME = os.path.expanduser("~")
DISTRO = os.environ["PLAYLY_TEST_DISTRO"]
PKG = os.environ["PLAYLY_TEST_PKG"]
PKG_FILE = os.environ["PLAYLY_TEST_FILE"]
ALIVE_SEC = int(os.environ.get("PLAYLY_TEST_ALIVE", "15"))
CFG = json.load(open(os.path.join(HARNESS, "distros.json"), encoding="utf-8"))[DISTRO]
ALLOW = json.load(open(os.path.join(HARNESS, "allowlist.json"), encoding="utf-8"))["patterns"]
DATA_DIR = os.path.join(HOME, ".local/share/com.playly.player/playly")
FORMATS = ["mp3", "flac", "m4a", "ogg", "opus", "wav"]
DISPLAY = ":99"
SINK = "testsink"

# Пакетные менеджеры: {file} — пакет, {pkgs} — список пакетов, {name} — имя установленного пакета
SUDO_ENV = "sudo env DEBIAN_FRONTEND=noninteractive "
FAMILIES = {
    "apt": {
        "refresh": SUDO_ENV + "apt-get update",
        "install_local": SUDO_ENV + "apt-get install -y {file}",
        "install": SUDO_ENV + "apt-get install -y --no-install-recommends {pkgs}",
        "remove": SUDO_ENV + "apt-get remove -y {name}",
        "name": "dpkg-deb -f {file} Package",
        "files": "dpkg -L {name}",
    },
    "dnf": {
        "refresh": "true",
        "install_local": "sudo dnf install -y {file}",
        "install": "sudo dnf install -y {pkgs}",
        "remove": "sudo dnf remove -y {name}",
        "name": "rpm -qp --qf '%{{NAME}}' {file}",
        "files": "rpm -ql {name}",
    },
    "zypper": {
        "refresh": "sudo zypper --non-interactive refresh",
        "install_local": "sudo zypper --non-interactive --no-gpg-checks install --recommends --allow-unsigned-rpm {file}",  # образ TW: onlyRequires, а десктоп ставит Recommends
        "install": "sudo zypper --non-interactive install --no-recommends {pkgs}",
        "remove": "sudo zypper --non-interactive remove {name}",
        "name": "rpm -qp --qf '%{{NAME}}' {file}",
        "files": "rpm -ql {name}",
    },
    "pacman": {
        "refresh": "sudo pacman -Sy --noconfirm",
        "install_local": None,
        "install": "sudo pacman -S --noconfirm --needed {pkgs}",
        "remove": None,
        "name": None,
        "files": None,
    },
}
FAM = FAMILIES[CFG["family"]]

# Строки лога запуска, которые считаются ошибкой (если их не разрешает allowlist.json)
ERROR_RE = re.compile(r"panicked at|\bERROR\b|CRITICAL|Segmentation fault|SIGSEGV|core dumped|"
                      r"\bAborted\b|\bAborting\b|EGL_BAD_|(?i:\bfatal\b)|thread '.*' panicked")

_runlog = open(os.path.join(R, "runner.log"), "a", encoding="utf-8")
_cmdlog = open(os.path.join(R, "commands.log"), "a", encoding="utf-8")
checks = []
started = time.time()
state = {}  # общие данные проверок: пути, pid, сессия WebDriver


def log(msg):
    line = f"[{time.time() - started:7.1f}s] {msg}"
    print(line, flush=True)
    _runlog.write(line + "\n")
    _runlog.flush()


def sh(cmd, timeout=900, env=None, cwd=None):
    """Команда оболочки: (код, вывод stdout+stderr). Всё пишется в commands.log"""
    t = time.time()
    try:
        p = subprocess.run(cmd, shell=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                           timeout=timeout, env=env, cwd=cwd)
        rc, out = p.returncode, p.stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired as e:
        rc, out = 124, (e.stdout or b"").decode("utf-8", "replace") + f"\n[timeout {timeout}s]"
    _cmdlog.write(f"\n$ {cmd}\n[rc={rc}, {time.time() - t:.1f}s]\n{out}\n")
    _cmdlog.flush()
    return rc, out


def tail(text, n=15):
    return "\n".join(text.strip().splitlines()[-n:])


def save():
    res = {
        "distro": DISTRO, "pkg": PKG, "file": os.path.basename(PKG_FILE),
        "started": time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime(started)),
        "durationSec": round(time.time() - started, 1),
        "summary": {s: sum(1 for c in checks if c["status"] == s) for s in ("pass", "fail", "skip")},
        "checks": checks,
    }
    with open(os.path.join(R, "result.json"), "w", encoding="utf-8") as f:
        json.dump(res, f, ensure_ascii=False, indent=2)


class Fail(Exception):
    pass


class Skip(Exception):
    pass


def check(cid, name, fn, *args):
    """Выполнить проверку: вернула — pass (с подробностями), Fail — fail, Skip — skip.
    Любое другое исключение — тоже fail, но с пометкой harness (ошибка самого теста)"""
    log(f"--- {cid} {name}")
    t = time.time()
    try:
        detail, status = fn(*args), "pass"
    except Fail as e:
        detail, status = e.args[0] if e.args else "", "fail"
    except Skip as e:
        detail, status = e.args[0] if e.args else "", "skip"
    except Exception as e:
        detail, status = {"harnessError": f"{type(e).__name__}: {e}", "trace": traceback.format_exc()[-1500:]}, "fail"
    checks.append({"id": cid, "name": name, "status": status, "sec": round(time.time() - t, 1), "detail": detail})
    log(f"    {status.upper()}: {json.dumps(detail, ensure_ascii=False)[:400]}")
    save()
    return status == "pass"


# ===== Процессы =====
def procs():
    """{pid: (ppid, comm, cmdline)} по /proc"""
    out = {}
    for d in os.listdir("/proc"):
        if not d.isdigit():
            continue
        try:
            with open(f"/proc/{d}/stat", "rb") as f:
                st = f.read().decode("utf-8", "replace")
            comm = st[st.index("(") + 1:st.rindex(")")]
            ppid = int(st[st.rindex(")") + 2:].split()[1])
            with open(f"/proc/{d}/cmdline", "rb") as f:
                cmd = f.read().replace(b"\0", b" ").decode("utf-8", "replace").strip()
            out[int(d)] = (ppid, comm, cmd)
        except (OSError, ValueError):
            pass
    return out


def playly_pids():
    """pid процессов самого Playly (имя процесса playly; у AppImage — тот же бинарник из распаковки)"""
    return sorted(p for p, (_, comm, _c) in procs().items() if comm == "playly")


def is_playly_descendant(pid):
    """pid — Playly или его потомок (WebKitWebProcess и т. п.)"""
    ps = procs()
    seen = 0
    while pid in ps and seen < 50:
        if ps[pid][1] == "playly":
            return True
        pid = ps[pid][0]
        seen += 1
    return False


def kill_playly():
    """Закрыть Playly и его процессы WebKit (и остатки прошлых запусков)"""
    for sig in (signal.SIGTERM, signal.SIGKILL):
        ps = procs()
        targets = [p for p, (_, comm, cmd) in ps.items()
                   if comm == "playly" or "WebKit" in comm or "Playly" in cmd.split(" ")[0]]
        for p in targets:
            try:
                os.kill(p, sig)
            except OSError:
                pass
        if not targets:
            return
        time.sleep(2)


def spawn(cmd, logname, env=None):
    f = open(os.path.join(R, logname), "ab")
    return subprocess.Popen(cmd, stdout=f, stderr=subprocess.STDOUT, env=env, start_new_session=True)


def app_env():
    env = dict(os.environ)
    env["DISPLAY"] = DISPLAY
    env.pop("WAYLAND_DISPLAY", None)
    if PKG == "appimage":
        env["APPIMAGE_EXTRACT_AND_RUN"] = "1"  # FUSE в контейнере нет
    return env


# ===== Окружение: X, звук, трей =====
def start_env():
    os.makedirs(os.path.join(HOME, ".config"), exist_ok=True)
    state["xvfb"] = spawn(["Xvfb", DISPLAY, "-screen", "0", "1600x1000x24", "-nolisten", "tcp"], "xvfb.log")
    for _ in range(50):
        if os.path.exists("/tmp/.X11-unix/X99"):
            break
        time.sleep(0.2)
    else:
        raise RuntimeError("Xvfb не запустился (xvfb.log)")
    # PulseAudio без стандартной конфигурации: только сокет и «нулевое» устройство, монитор которого пишем parec
    state["pulse"] = spawn(["pulseaudio", "-n", "--daemonize=no", "--exit-idle-time=-1", "--log-target=stderr",
                            "-L", "module-native-protocol-unix",
                            "-L", f"module-null-sink sink_name={SINK} rate=48000 channels=2",
                            "-L", "module-always-sink"], "pulseaudio.log")
    for _ in range(50):
        if sh("pactl info", timeout=5)[0] == 0:
            break
        time.sleep(0.3)
    else:
        raise RuntimeError("PulseAudio не запустился (pulseaudio.log)")
    sh(f"pactl set-default-sink {SINK}")
    # Наблюдатель трея — до запуска Playly
    state["sni_log"] = os.path.join(R, "sni.jsonl")
    state["sni"] = spawn([sys.executable, os.path.join(HARNESS, "sni_watcher.py"), state["sni_log"]], "sni-watcher.log")
    for _ in range(50):
        if os.path.exists(state["sni_log"]):
            break
        time.sleep(0.2)
    log(f"env ready: DISPLAY={DISPLAY}, DBUS={os.environ.get('DBUS_SESSION_BUS_ADDRESS')}")


def seed_library():
    """Библиотека из /testdata: профиль (без онбординга), настройки (английский, без «что нового»
    и предложения экономии) и по треку на каждый формат"""
    os.makedirs(DATA_DIR, exist_ok=True)
    now = int(time.time() * 1000)
    tracks = []
    for i, fmt in enumerate(FORMATS):
        tracks.append({
            "id": now + i, "title": f"Tone {fmt}", "artist": "Playly Test", "album": "Smoke", "genre": "Test",
            "duration": "0:30", "liked": False, "cover": None, "coverFile": None,
            "filePath": f"/testdata/tone.{fmt}", "addedAt": now - i * 1000, "fileModifiedAt": now - i * 1000,
        })
    files = {
        "user.json": {"nickname": "Tester"},
        "settings.json": {"language": "en", "changelogLanguage": "en", "lastSeenVersion": "2.1.0",
                          "powerSavePrompted": True, "volume": 100, "isMuted": False},
        "tracks.json": tracks,
        "playlists.json": [],
    }
    for name, data in files.items():
        with open(os.path.join(DATA_DIR, name), "w", encoding="utf-8") as f:
            json.dump(data, f)
    state["tracks"] = tracks


def read_settings():
    try:
        return json.load(open(os.path.join(DATA_DIR, "settings.json"), encoding="utf-8"))
    except Exception as e:
        return {"error": str(e)}


def scan_log(path):
    """Строки-ошибки из лога запуска, не разрешённые allowlist.json; и разрешённые (для отчёта)"""
    bad, allowed = [], {}
    try:
        text = open(path, encoding="utf-8", errors="replace").read()
    except OSError:
        return ["(лога нет)"], {}
    for line in text.splitlines():
        if not ERROR_RE.search(line):
            continue
        hit = next((a for a in ALLOW if re.search(a["re"], line)), None)
        if hit:
            allowed[hit["re"]] = allowed.get(hit["re"], 0) + 1
        else:
            bad.append(line.strip()[:300])
    return bad, allowed


# ===== 1. Установка, .desktop и значки, ldd =====
def c_install():
    detail = {"file": os.path.basename(PKG_FILE)}
    if PKG == "appimage":
        app = os.path.join(HOME, "Playly.AppImage")
        shutil.copy(PKG_FILE, app)  # пакет смонтирован только для чтения, а бит +x с Windows не доезжает
        os.chmod(app, 0o755)
        detail["fuse"] = {"/dev/fuse": os.path.exists("/dev/fuse"),
                          "libfuse.so.2": sh("ldconfig -p | grep -c 'libfuse.so.2'")[1].strip() not in ("", "0")}
        root = os.path.join(HOME, "appimage")
        os.makedirs(root, exist_ok=True)
        rc, out = sh(f"'{app}' --appimage-extract", cwd=root, timeout=300)
        sq = os.path.join(root, "squashfs-root")
        if rc != 0 or not os.path.isdir(sq):
            raise Fail({**detail, "error": "--appimage-extract не удался", "rc": rc, "out": tail(out)})
        state.update(app=app, appdir=sq, binary=os.path.join(sq, "usr/bin/playly"), launch=[app])
        detail["note"] = "FUSE нет: запуск через APPIMAGE_EXTRACT_AND_RUN=1, проверки файлов — по --appimage-extract"
        # AppImage рассчитан на рабочий стол: GTK3 (с ним harfbuzz, fribidi, fontconfig) и Mesa (libEGL, libgbm)
        # linuxdeploy в образ не кладёт. В голом контейнере их нет — ставим эту «базу рабочего стола»
        base = CFG.get("appimageBase") or []
        if base:
            sh(FAM["refresh"], timeout=600)
            rc, out = sh(FAM["install"].format(pkgs=" ".join(base)), timeout=1200)
            detail["desktopBase"] = {"pkgs": base, "rc": rc}
            if rc != 0:
                raise Fail({**detail, "error": "не удалось поставить базу рабочего стола", "out": tail(out)})
        if not os.access(state["binary"], os.X_OK):
            raise Fail({**detail, "error": "в AppImage нет usr/bin/playly"})
        return detail
    if not FAM["install_local"]:
        raise Skip(f"{CFG['family']}: пакета {PKG} для этого дистрибутива нет")
    rc, out = sh(FAM["refresh"], timeout=600)
    detail["refresh_rc"] = rc
    rc, name = sh(FAM["name"].format(file=PKG_FILE))
    state["pkgname"] = name.strip().splitlines()[-1] if rc == 0 else "playly"
    rc, out = sh(FAM["install_local"].format(file=PKG_FILE), timeout=1200)
    detail.update(pkgname=state["pkgname"], rc=rc)
    if rc != 0:
        raise Fail({**detail, "out": tail(out, 25)})
    m = re.search(r"(\d+) newly installed", out)
    if m:
        detail["newlyInstalled"] = int(m.group(1))
    rc, files = sh(FAM["files"].format(name=state["pkgname"]))
    state["pkgfiles"] = [f for f in files.splitlines() if f.startswith("/")]
    detail["files"] = len(state["pkgfiles"])
    state.update(binary="/usr/bin/playly", launch=["/usr/bin/playly"])
    if not os.access("/usr/bin/playly", os.X_OK):
        raise Fail({**detail, "error": "/usr/bin/playly нет или не исполняемый"})
    return detail


def parse_desktop(path):
    entry, section = {}, None
    for line in open(path, encoding="utf-8", errors="replace"):
        line = line.strip()
        if line.startswith("["):
            section = line
        elif section == "[Desktop Entry]" and "=" in line:
            k, v = line.split("=", 1)
            entry.setdefault(k.strip(), v.strip())
    return entry


def c_desktop():
    if PKG == "appimage":
        base = state["appdir"]
        desktops = glob.glob(os.path.join(base, "*.desktop")) + glob.glob(os.path.join(base, "usr/share/applications/*.desktop"))
    else:
        base = "/"
        desktops = [f for f in state.get("pkgfiles", []) if f.endswith(".desktop") and os.path.isfile(f)]
    if not desktops:
        raise Fail("нет .desktop файла")
    d = parse_desktop(desktops[0])
    detail = {"desktop": desktops[0].replace(base, "/") if PKG == "appimage" else desktops[0],
              "Name": d.get("Name"), "Exec": d.get("Exec"), "Icon": d.get("Icon"),
              "Categories": d.get("Categories"), "MimeType": d.get("MimeType")}
    problems = []
    for key in ("Name", "Exec", "Icon", "Type"):
        if not d.get(key):
            problems.append(f"нет {key}=")
    exe = (d.get("Exec") or "").split(" ")[0]
    if PKG != "appimage" and exe and not (os.path.isabs(exe) and os.access(exe, os.X_OK)) and not shutil.which(exe):
        problems.append(f"Exec={exe} не найден")
    icon = d.get("Icon") or "?"
    icons = sorted(glob.glob(os.path.join(base, f"usr/share/icons/hicolor/*/apps/{icon}.*")))
    detail["iconSizes"] = [p.split("/hicolor/")[1].split("/")[0] for p in icons]
    if len(icons) < 2:
        problems.append(f"значков {icon} в hicolor: {len(icons)} (ожидается несколько размеров)")
    if PKG == "appimage" and not os.path.exists(os.path.join(base, ".DirIcon")):
        problems.append("нет .DirIcon")
    if problems:
        raise Fail({**detail, "problems": problems})
    return detail


def c_ldd():
    targets = [state["binary"]]
    env = None
    if PKG == "appimage":
        sq = state["appdir"]
        # Как AppRun: сначала библиотеки из AppImage
        libs = [os.path.join(sq, p) for p in ("usr/lib", "usr/lib/x86_64-linux-gnu", "usr/lib64", "lib/x86_64-linux-gnu")]
        env = dict(os.environ, LD_LIBRARY_PATH=":".join(p for p in libs if os.path.isdir(p)))
        targets += sorted(glob.glob(os.path.join(sq, "usr/lib/**/WebKit*Process"), recursive=True))[:4]
    detail, missing = {"checked": [t.replace(state.get("appdir", "#"), "<appdir>") for t in targets]}, []
    for t in targets:
        rc, out = sh(f"ldd '{t}'", env=env)
        miss = [ln.strip() for ln in out.splitlines() if "not found" in ln]
        missing += [f"{os.path.basename(t)}: {m}" for m in miss]
        if t == state["binary"]:
            detail["libs"] = len(out.splitlines())
    if missing:
        raise Fail({**detail, "notFound": missing})
    return detail


# ===== 2. Запуск (без WebDriver), 3. окно, 2b. второй экземпляр, 7. трей =====
def c_launch():
    kill_playly()
    state["direct_log"] = os.path.join(R, "app-direct.log")
    state["proc"] = spawn(state["launch"], "app-direct.log", env=app_env())
    t = time.time()
    while time.time() - t < ALIVE_SEC:
        if state["proc"].poll() is not None:
            break
        time.sleep(0.5)
    rc = state["proc"].poll()
    pids = playly_pids()
    bad, allowed = scan_log(state["direct_log"])
    detail = {"aliveSec": round(time.time() - t, 1), "exitCode": rc, "playlyPids": pids,
              "allowedNoise": allowed}
    if rc is not None or not pids:
        raise Fail({**detail, "error": "процесс завершился", "logTail": tail(open(state["direct_log"], errors="replace").read(), 30)})
    if bad:
        raise Fail({**detail, "errorLines": bad[:30]})
    return detail


def windows(visible=True):
    rc, out = sh(f"DISPLAY={DISPLAY} xdotool search {'--onlyvisible ' if visible else ''}--name '^Playly$'", timeout=15)
    return [w for w in out.split() if w.isdigit()]


def c_window():
    wins = []
    for _ in range(20):
        wins = windows()
        if wins:
            break
        time.sleep(0.5)
    if not wins:
        _, tree = sh(f"DISPLAY={DISPLAY} xwininfo -root -tree | head -60")
        raise Fail({"error": "видимого окна Playly нет", "hidden": windows(False), "tree": tail(tree, 40)})
    detail = {"windows": []}
    for w in wins:
        _, info = sh(f"DISPLAY={DISPLAY} xwininfo -id {w}")
        g = {k: int(v) for k, v in re.findall(r"(Width|Height): (\d+)", info)}
        mapped = re.search(r"Map State: (\w+)", info)
        detail["windows"].append({"id": w, **g, "map": mapped.group(1) if mapped else "?"})
    if not any(x.get("Width", 0) > 100 and x.get("Height", 0) > 100 for x in detail["windows"]):
        raise Fail({**detail, "error": "размер окна 0 или крошечный"})
    return detail


def c_single_instance():
    before = playly_pids()
    p = spawn(state["launch"], "app-second.log", env=app_env())
    try:
        rc = p.wait(timeout=20)
    except subprocess.TimeoutExpired:
        p.kill()
        raise Fail({"error": "второй запуск не завершился за 20 с (single-instance не сработал)",
                    "playlyPids": playly_pids()})
    time.sleep(1)
    after = playly_pids()
    detail = {"secondExit": rc, "pidsBefore": before, "pidsAfter": after, "visibleWindows": len(windows())}
    if state["proc"].poll() is not None or not set(before) & set(after):
        raise Fail({**detail, "error": "первый экземпляр закрылся"})
    return detail


def c_tray():
    regs = []
    for _ in range(20):
        try:
            regs = [json.loads(ln) for ln in open(state["sni_log"], encoding="utf-8") if ln.strip()]
        except OSError:
            regs = []
        items = [r for r in regs if r.get("event") == "item"]
        if items:
            break
        time.sleep(0.5)
    items = [r for r in regs if r.get("event") == "item"]
    if not any(r.get("event") == "watcher-ready" for r in regs):
        raise Fail({"error": "наблюдатель трея не поднялся (sni-watcher.log)", "events": regs})
    if not items:
        raise Fail({"error": "Playly не зарегистрировал значок в StatusNotifierWatcher", "events": regs})
    return {"items": [{"arg": r["arg"], **r.get("props", {})} for r in items]}


def c_mpris_presence():
    """Сервис MPRIS при обычном запуске (сама проверка 8 — позже, когда трек играет)"""
    rc, out = sh("playerctl -l", timeout=10)
    state["mpris_players"] = out.split()
    rc2, out2 = sh("dbus-send --session --print-reply --dest=org.freedesktop.DBus /org/freedesktop/DBus "
                   "org.freedesktop.DBus.ListNames", timeout=10)
    names = re.findall(r'string "([^"]+)"', out2)
    state["mpris_names"] = [n for n in names if n.startswith("org.mpris.MediaPlayer2.")]
    if not any(n.startswith("org.mpris.MediaPlayer2.playly") for n in names):
        raise Skip({"absent": True, "playerctl": out.strip(), "mprisNames": state["mpris_names"]})
    return {"mprisNames": state["mpris_names"]}


# ===== WebDriver: tauri-driver + WebKitWebDriver =====
def c_webdriver_setup():
    """После проверки зависимостей: ставим WebKitWebDriver (тянет WebKitGTK) и открываем сессию"""
    kill_playly()
    env = app_env()
    bundled = "/tools/WebKitWebDriver-appimage"
    if PKG == "appimage" and os.path.exists(bundled):
        # AppImage несёт свой WebKitGTK (из образа сборки Ubuntu 22.04). Драйвер дистрибутива другой версии
        # говорит на другом протоколе автоматизации ('Automation.resolveBrowsingContext' was not found),
        # поэтому берём WebKitWebDriver из того же образа и его библиотеки — из самого AppImage.
        # Библиотеки AppImage — только самому драйверу (ld.so --library-path не наследуется):
        # через LD_LIBRARY_PATH их получило бы и запущенное драйвером приложение (EGL_BAD_PARAMETER).
        shutil.copy(bundled, "/tmp/WebKitWebDriver.bin")
        os.chmod("/tmp/WebKitWebDriver.bin", 0o755)
        libs = ":".join(os.path.join(state["appdir"], d) for d in ("usr/lib/x86_64-linux-gnu", "usr/lib"))
        native = "/tmp/WebKitWebDriver"
        with open(native, "w") as f:
            f.write(f'#!/bin/sh\nexec /lib64/ld-linux-x86-64.so.2 --library-path "{libs}" /tmp/WebKitWebDriver.bin "$@"\n')
        os.chmod(native, 0o755)
    else:
        rc, out = sh(FAM["install"].format(pkgs=" ".join(CFG["webdriver"])), timeout=1200)
        if rc != 0:
            raise Fail({"error": "не удалось поставить WebKitWebDriver", "pkgs": CFG["webdriver"], "out": tail(out)})
        native = shutil.which("WebKitWebDriver") or next(iter(glob.glob("/usr/lib*/**/WebKitWebDriver", recursive=True)), None)
        if not native:
            raise Fail({"error": "WebKitWebDriver не найден после установки", "pkgs": CFG["webdriver"]})
    td = "/tools/tauri-driver"
    if not os.access(td, os.X_OK):
        shutil.copy(td, "/tmp/tauri-driver")
        os.chmod("/tmp/tauri-driver", 0o755)
        td = "/tmp/tauri-driver"
    state["td"] = spawn([td, "--port", "4444", "--native-port", "4445", "--native-driver", native],
                        "tauri-driver.log", env=env)
    wd = WebDriver()
    if not wd.ready(30):
        raise Fail({"error": "tauri-driver не отвечает на :4444", "log": tail(open(os.path.join(R, "tauri-driver.log"), errors="replace").read())})
    v = wd.new_session({"tauri:options": {"application": state["launch"][0]}})
    wd.set_script_timeout(30000)
    state["wd"] = wd
    return {"nativeDriver": native, "browser": v.get("capabilities", {}).get("browserName"),
            "browserVersion": v.get("capabilities", {}).get("browserVersion")}


def need_wd():
    if "wd" not in state:
        raise Skip("нет сессии WebDriver (см. проверку 4-webdriver)")
    return state["wd"]


INVOKE_JS = """
const [cmd, args, done] = [arguments[0], arguments[1], arguments[arguments.length - 1]];
const ipc = window.__TAURI_INTERNALS__;
if (!ipc) { done({ok: false, error: 'нет window.__TAURI_INTERNALS__'}); return; }
ipc.invoke(cmd, args || {}).then((r) => done({ok: true, result: r}), (e) => done({ok: false, error: String(e)}));
"""


def invoke(wd, cmd, args=None):
    return wd.js_async(INVOKE_JS, cmd, args or {})


MAIN_UI_JS = "return document.querySelectorAll('.nav-item').length > 0 && !!document.querySelector('.player')"


def c_ui():
    wd = need_wd()
    ok = wd.wait_js(MAIN_UI_JS, timeout=40)
    info = wd.js("""return {title: document.title, url: location.href, readyState: document.readyState,
        navItems: document.querySelectorAll('.nav-item').length, player: !!document.querySelector('.player'),
        onboarding: !!document.querySelector('.onboarding, [class*="onboard"]'),
        lang: document.documentElement.lang, dir: document.documentElement.dir,
        mediaSessionApi: 'mediaSession' in navigator,
        text: (document.body.innerText || '').slice(0, 200)}""")
    detail = {"dom": info}
    if not ok:
        raise Fail({**detail, "error": "главный экран не появился за 40 с (.nav-item/.player)"})
    if info.get("title") != "Playly":
        raise Fail({**detail, "error": "document.title не Playly"})
    r1 = invoke(wd, "mini_enabled")
    r2 = invoke(wd, "read_library_json", {"name": "tracks.json"})
    detail["ipc"] = {"mini_enabled": r1}
    if not r1.get("ok") or not r2.get("ok"):
        raise Fail({**detail, "error": "IPC не отвечает", "read_library_json": r2})
    n = len(json.loads(r2["result"] or "[]"))
    detail["ipc"]["tracksJson"] = n
    if n != len(FORMATS):
        raise Fail({**detail, "error": f"в tracks.json {n} треков вместо {len(FORMATS)}"})
    return detail


# ===== 5. Звук: каждый формат играет, позиция растёт, звук доходит до нулевого устройства PulseAudio =====
PLAYER_FN = """(() => { const q = (s) => document.querySelector(s);
  return {name: q('.player .p-name')?.textContent || null,
          times: [...document.querySelectorAll('.player .p-time')].map((e) => e.textContent),
          paused: q('.player .eq-mini') ? q('.player .eq-mini').classList.contains('paused') : null,
          playTitle: q('.player .p-play')?.getAttribute('title') || null} })()"""
PLAYER_JS = "return " + PLAYER_FN
CLS = "contains(concat(' ', normalize-space(@class), ' '), ' {} ')"
# «Все треки» (TracksView) — CSS-модули: классы вида _trackRow_<хеш>; в плейлистах — обычные track-row
ROW_XPATH = ("//div[contains(@class, 'trackRow') or " + CLS.format('track-row') + "]"
             "[.//div[(contains(@class, 'trTitle') or " + CLS.format('tr-title') + ") and text()='{}']]")
ROWS_CSS = "[class*=trackRow], .track-row"
NAV_XPATH = f"(//*[{CLS.format('nav-item')}])[2]"


def mmss(text):
    m = re.match(r"^(\d+):(\d\d)$", (text or "").strip())
    return int(m.group(1)) * 60 + int(m.group(2)) if m else None


def sink_inputs():
    _, out = sh("pactl list sink-inputs", timeout=10)
    res = []
    for block in re.split(r"\n(?=Sink Input #)", out):
        if not block.startswith("Sink Input #"):
            continue
        props = dict(re.findall(r'^\s*([\w.]+) = "([^"]*)"', block, re.M))
        corked = re.search(r"Corked: (\w+)", block)
        pid = int(props.get("application.process.id", "0") or 0)
        res.append({"app": props.get("application.name"), "binary": props.get("application.process.binary"),
                    "pid": pid, "corked": corked.group(1) if corked else None, "playly": is_playly_descendant(pid)})
    return res


def record_rms(sec=1.5):
    """RMS и пик (доли полной шкалы) того, что сейчас звучит в нулевом устройстве.
    0 сэмплов — parec не успел подключиться к монитору (а не тишина: тишина — это нулевые сэмплы), пишем ещё раз."""
    for _ in range(3):
        r = _record_once(sec)
        if r[2]:
            return r
    return r


def _record_once(sec):
    p = subprocess.Popen(["parec", f"--device={SINK}.monitor", "--raw", "--format=s16le", "--rate=48000",
                          "--channels=2", "--latency-msec=50"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    time.sleep(sec)
    p.terminate()
    data = p.stdout.read()
    p.wait()
    a = array("h")
    a.frombytes(data[: len(data) // 2 * 2])
    a = a[int(48000 * 2 * 0.3):]  # первые 0,3 с — задержка буфера
    if not a:
        return 0.0, 0.0, 0
    rms = math.sqrt(sum(x * x for x in a) / len(a)) / 32768
    return round(rms, 4), round(max(abs(x) for x in a) / 32768, 4), len(a)


PROBE_JS = r"""
const mode = arguments[0], done = arguments[arguments.length - 1];
(async () => {
  try {
    window.__probe && window.__probe.stop();
    const wav = () => {
      const rate = 48000, n = rate * 4, b = new ArrayBuffer(44 + n * 2), v = new DataView(b);
      const w = (o, s) => [...s].forEach((c, i) => v.setUint8(o + i, c.charCodeAt(0)));
      w(0, 'RIFF'); v.setUint32(4, 36 + n * 2, true); w(8, 'WAVE'); w(12, 'fmt ');
      v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true);
      v.setUint32(24, rate, true); v.setUint32(28, rate * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true);
      w(36, 'data'); v.setUint32(40, n * 2, true);
      for (let i = 0; i < n; i++) v.setInt16(44 + i * 2, Math.sin(i * 2 * Math.PI * 440 / rate) * 16000, true);
      return URL.createObjectURL(new Blob([b], { type: 'audio/wav' }));
    };
    let ctx = null, el = null;
    const opts = mode.includes('lat') ? { latencyHint: 'playback' } : {};
    if (mode === 'osc') {
      ctx = new AudioContext(); const o = ctx.createOscillator(); const g = ctx.createGain(); g.gain.value = 0.5;
      o.connect(g); g.connect(ctx.destination); o.start(); await ctx.resume();
    } else if (mode === 'audio') {
      el = new Audio(); el.src = wav(); await el.play();
    } else {
      /* MediaElementSource; lat — latencyHint playback, susp — контекст сначала на паузе, chain — цепочка как в движке */
      ctx = new AudioContext(opts); el = new Audio(); el.preload = 'auto';
      let out = ctx.destination;
      const fader = ctx.createGain();
      if (mode.includes('chain')) {
        const an = ctx.createAnalyser(); an.connect(ctx.destination);
        const comp = ctx.createDynamicsCompressor(); const wet = ctx.createGain(); wet.gain.value = 0;
        const dry = ctx.createGain(); dry.connect(an); comp.connect(wet); wet.connect(an);
        let node = ctx.createGain(); const pre = node;
        for (let i = 0; i < 10; i++) { const b = ctx.createBiquadFilter(); b.type = 'peaking'; b.frequency.value = 100 * (i + 1); node.connect(b); node = b; }
        node.connect(dry); node.connect(comp);
        fader.connect(pre);
      } else fader.connect(out);
      const gain = ctx.createGain(); gain.connect(fader);
      ctx.createMediaElementSource(el).connect(gain);
      if (mode.includes('susp')) { await ctx.suspend(); await new Promise((r) => setTimeout(r, 400)); }
      el.src = wav();
      await new Promise((r) => { el.oncanplay = r; setTimeout(r, 3000); });
      if (mode.includes('chain')) { const now = ctx.currentTime; fader.gain.cancelScheduledValues(0); fader.gain.setValueAtTime(fader.gain.value, now); fader.gain.linearRampToValueAtTime(1, now + 0.14); }
      await ctx.resume();
      await el.play();
      if (mode.includes('cycle')) {
        /* как пауза движка: дорожка играет, потом pause + suspend, потом resume — сколько длится сам вызов */
        await new Promise((r) => setTimeout(r, 800)); el.pause(); await ctx.suspend();
        await new Promise((r) => setTimeout(r, 400));
        const t = performance.now(); const p = ctx.resume(); const sync = performance.now() - t; await p;
        window.__cycle = { syncMs: Math.round(sync), totalMs: Math.round(performance.now() - t) };
        await el.play();
      }
    }
    window.__probe = { stop: () => { el && el.pause(); ctx && ctx.close(); } };
    await new Promise((r) => setTimeout(r, 300));
    done({ ok: true, cycle: window.__cycle || null, ctx: ctx && ctx.state, rate: ctx && ctx.sampleRate, t: el && el.currentTime, paused: el && el.paused });
  } catch (e) { done({ ok: false, error: String(e) }); }
})();
"""


def audio_probe(wd):
    """Диагностика тишины: что из звеньев WebKit даёт звук — осциллятор Web Audio, простой <audio>
    или <audio> через MediaElementSource. Плеер Playly на это время ставим на паузу (пробел)"""
    res = {}
    wd.js("document.querySelector('.player .p-play')?.click()")
    time.sleep(0.5)
    res["silentBefore"] = record_rms(1.0)[0]
    wd.set_script_timeout(90000)
    for mode in ("osc", "audio", "mes", "mes-cycle"):
        try:
            r = wd.js_async(PROBE_JS, mode, timeout=100)
        except Exception as e:
            r = {"ok": False, "error": str(e)[:200]}
        r["rms"] = record_rms(1.5)[0] if r.get("ok") else None
        res[mode] = r
    try:
        wd.js("window.__probe && window.__probe.stop()")
    except Exception:
        pass
    return res


def c_open_tracks():
    wd = need_wd()
    nav = wd.find("xpath", NAV_XPATH)
    if not nav:
        raise Fail("нет пункта «Треки» (.nav-item[1])")
    wd.click(nav)
    n = wd.wait_js("const n = document.querySelectorAll(arguments[1]).length; return n >= arguments[0] ? n : 0",
                   len(FORMATS), ROWS_CSS, timeout=20)
    if not n:
        raise Fail({"error": "список треков не появился", "rows": wd.js("return document.querySelectorAll(arguments[0]).length", ROWS_CSS),
                    "text": wd.js("return document.body.innerText.slice(0, 300)")})
    return {"rows": n}


def c_play(fmt):
    wd = need_wd()
    title = f"Tone {fmt}"
    # Сразу после старта прошлого трека строка бывает на миг «not interactable» (перерисовка списка):
    # ищем заново, прокручиваем к ней и пробуем ещё раз
    for attempt in range(3):
        row = wd.find("xpath", ROW_XPATH.format(title))
        if not row:
            raise Fail(f"нет строки трека {title}")
        try:
            wd.js("arguments[0].scrollIntoView({block: 'center'})", row)
            wd.click(row)
            break
        except WDError as e:
            if "not interactable" not in str(e) or attempt == 2:
                raise
            time.sleep(0.7)
    st = wd.wait_js("const s = " + PLAYER_FN + "; "
                    "return s.name === arguments[0] && s.times[0] && s.times[0] !== '0:00' ? s : null",
                    title, timeout=15)
    st0 = wd.js(PLAYER_JS)
    detail = {"player": st0}
    if not st:
        raise Fail({**detail, "error": "трек не начал играть за 15 с (имя в плеере / время 0:00)",
                    "toast": wd.js("return [...document.querySelectorAll('[class*=toast]')].map(e => e.innerText).join(' | ').slice(0, 300)")})
    t0 = mmss(st0["times"][0])
    rms, peak, samples = record_rms(1.5)
    inputs = sink_inputs()
    time.sleep(1.5)
    st1 = wd.js(PLAYER_JS)
    t1 = mmss(st1["times"][0])
    detail.update(position=[t0, t1], duration=st1["times"][-1] if st1["times"] else None,
                  rms=rms, peak=peak, sinkInputs=inputs)
    problems = []
    if t0 is None or t1 is None or t1 <= t0:
        problems.append("позиция не растёт")
    if not any(i["playly"] for i in inputs):
        problems.append("в pactl list sink-inputs нет потока Playly")
    if rms < 0.005:
        problems.append(f"в нулевом устройстве тишина (RMS {rms}, сэмплов {samples})")
    if problems:
        if rms < 0.005 and "audioProbe" not in state:
            state["audioProbe"] = audio_probe(wd)
            detail["audioProbe"] = state["audioProbe"]
        raise Fail({**detail, "problems": problems})
    return detail


# ===== 8. MPRIS =====
def playerctl(args, player=None):
    rc, out = sh(f"playerctl {'-p ' + player + ' ' if player else ''}{args}", timeout=10)
    return rc, out.strip()


MPRIS_DIAG_HOOK = r"""
if (!window.__diag) {
  window.__diag = []; const t0 = performance.now(); const push = (k, v) => window.__diag.push([Math.round(performance.now() - t0), k, v]);
  for (const k of ['warn', 'error']) { const f = console[k]; console[k] = (...a) => { push(k, a.map(String).join(' ').slice(0, 300)); f.apply(console, a); }; }
  const I = window.__TAURI_INTERNALS__;
  const id = I.transformCallback((e) => push('event', JSON.stringify(e.payload)));
  I.invoke('plugin:event|listen', { event: 'playly://media-control', target: { kind: 'Any' }, handler: id });
  setInterval(() => { const q = document.querySelector('.player .eq-mini'); push('ui', q ? (q.classList.contains('paused') ? 'paused' : 'playing') : '?'); }, 250);
}
return true;
"""


def mpris_diag(wd, pl):
    """На провале play-pause: когда приходят события в окно, что пишет консоль, как меняется интерфейс"""
    wd.js(MPRIS_DIAG_HOOK)
    out = {"toggles": []}
    for _ in range(2):
        t = time.time()
        playerctl("play-pause", pl)
        seen = []
        for _ in range(16):
            time.sleep(0.5)
            seen.append(playerctl("status", pl)[1])
        out["toggles"].append({"status": seen})
    log_ = wd.js("return window.__diag")
    # подряд одинаковые ui-строки схлопываем
    comp = []
    for e in log_:
        if comp and e[1] == "ui" and comp[-1][1] == "ui" and comp[-1][2] == e[2]:
            continue
        comp.append(e)
    out["log"] = comp[:80]
    return out


def c_mpris():
    wd = need_wd()
    _, lst = playerctl("-l")
    players = [p for p in lst.split() if p.startswith("playly")]
    if not players:
        raise Skip({"absent": True, "playerctl -l": lst, "note": "org.mpris.MediaPlayer2.playly нет на шине"})
    pl = players[0]
    expected = wd.js(PLAYER_JS)["name"]
    _, title = playerctl("metadata xesam:title", pl)
    _, status0 = playerctl("status", pl)
    detail = {"player": pl, "title": title, "expected": expected, "status": [status0]}
    problems = []
    if title != expected:
        problems.append(f"xesam:title «{title}» вместо «{expected}»")
    for want in ("Paused", "Playing"):
        playerctl("play-pause", pl)
        got = None
        for _ in range(10):
            time.sleep(0.5)
            _, got = playerctl("status", pl)
            if got == want:
                break
        ui = wd.js(PLAYER_JS)
        detail["status"].append(got)
        detail.setdefault("uiPaused", []).append(ui["paused"])
        if got != want:
            problems.append(f"после play-pause статус {got} вместо {want}")
        if ui["paused"] is not None and ui["paused"] != (want == "Paused"):
            problems.append(f"после play-pause интерфейс не {want}")
    _, p0 = playerctl("position", pl)
    time.sleep(2)
    _, p1 = playerctl("position", pl)
    detail["position"] = [p0, p1]
    try:
        if float(p1) <= float(p0):
            problems.append("Position не растёт")
    except ValueError:
        problems.append("Position не читается")
    if problems:
        try:
            detail["diag"] = mpris_diag(wd, pl)
        except Exception as e:
            detail["diag"] = {"error": str(e)[:300]}
        raise Fail({**detail, "problems": problems})
    return detail


# ===== 6. Языки: RTL и CJK (иероглиф не «тофу») =====
SET_LANG_JS = """
const [lang, done] = [arguments[0], arguments[arguments.length - 1]];
const ipc = window.__TAURI_INTERNALS__;
ipc.invoke('read_library_json', {name: 'settings.json'})
  .then((t) => { const s = t ? JSON.parse(t) : {}; s.language = lang;
                 return ipc.invoke('write_library_json', {name: 'settings.json', contents: JSON.stringify(s)}); })
  .then(() => done({ok: true}), (e) => done({ok: false, error: String(e)}));
"""
# Подпись отрисовки символа на canvas шрифтом интерфейса. Нет глифа — рисуется .notdef («тофу»),
# одинаковый для любых отсутствующих символов: сравниваем с заведомо пустыми U+0378 и U+0379
GLYPH_JS = """
const ch = arguments[0];
const font = '40px ' + getComputedStyle(document.body).fontFamily;
const sig = (c) => { const cv = document.createElement('canvas'); cv.width = 80; cv.height = 64;
  const x = cv.getContext('2d'); x.fillStyle = '#000'; x.fillRect(0, 0, 80, 64); x.fillStyle = '#fff';
  x.font = font; x.textBaseline = 'top'; x.fillText(c, 8, 8);
  const d = x.getImageData(0, 0, 80, 64).data; let h = 0, n = 0;
  for (let i = 0; i < d.length; i += 4) { h = (h * 31 + d[i]) | 0; if (d[i] > 40) n++; }
  return {hash: h, ink: n, width: Math.round(x.measureText(c).width * 10) / 10}; };
const a = sig(ch), m1 = sig('\u0378'), m2 = sig('\u0379');
const consistent = m1.hash === m2.hash;
return {ch, font, glyph: a, missing: m1, tofuConsistent: consistent,
        tofu: a.ink === 0 || (consistent ? a.hash === m1.hash : false),
        fontsCheck: document.fonts.check(font, ch)};
"""
LANGS = {
    "ar": {"dir": "rtl", "re": r"[\u0600-\u06FF]", "fc": "ar"},
    "zh-CN": {"dir": "ltr", "re": r"[\u4E00-\u9FFF]", "fc": "zh-cn"},
    "ja": {"dir": "ltr", "re": r"[\u3040-\u30FF\u4E00-\u9FFF]", "fc": "ja"},
}


def c_lang(lang):
    wd = need_wd()
    spec = LANGS[lang]
    r = wd.js_async(SET_LANG_JS, lang)
    if not r.get("ok"):
        raise Fail({"error": "не удалось записать язык в settings.json", "ipc": r})
    wd.js("setTimeout(() => location.reload(), 50); return true")
    time.sleep(1.5)
    ok = wd.wait_js("return document.documentElement.lang === arguments[0] && document.querySelectorAll('.nav-item').length > 0",
                    lang, timeout=40)
    dom = wd.js("return {lang: document.documentElement.lang, dir: document.documentElement.dir,"
                " nav: [...document.querySelectorAll('.nav-item')].map((e) => e.innerText.trim()).slice(0, 5)}")
    _, fc = sh(f"fc-list :lang={spec['fc']} family | sort -u | head -5")
    detail = {"dom": dom, "systemFonts": fc.strip().splitlines()}
    if not ok:
        raise Fail({**detail, "error": f"после перезагрузки <html lang> не {lang}"})
    problems = []
    if dom["dir"] != spec["dir"]:
        problems.append(f"<html dir={dom['dir']}> вместо {spec['dir']}")
    text = " ".join(dom["nav"])
    chars = re.findall(spec["re"], text)
    if not chars:
        problems.append("в пунктах меню нет символов этой письменности")
    else:
        g = wd.js(GLYPH_JS, chars[0])
        detail["glyph"] = g
        if g["tofu"] and PKG == "appimage" and lang in ("zh-CN", "ja") and not detail["systemFonts"]:
            # deb и rpm рекомендуют шрифты CJK, AppImage ничего поставить не может: на системе без них — тофу
            raise Skip({**detail, "note": "нет системного шрифта CJK: AppImage не тянет зависимостей "
                                          "(на рабочем столе шрифт обычно есть; deb/rpm его рекомендуют)"})
        if g["tofu"]:
            problems.append(f"символ {chars[0]} рисуется «тофу» (нет шрифта с этим глифом)")
        elif not g["tofuConsistent"]:
            detail["note"] = "отсутствующие символы рисуются по-разному — проверка тофу только по пустому глифу"
    if problems:
        raise Fail({**detail, "problems": problems})
    return detail


# ===== 9. Удаление =====
def c_uninstall():
    if PKG == "appimage":
        raise Skip("n/a: AppImage не устанавливается пакетным менеджером")
    if not FAM["remove"] or "pkgname" not in state:
        raise Skip("пакет не установлен")
    rc, out = sh(FAM["remove"].format(name=state["pkgname"]), timeout=600)
    left = [f for f in ("/usr/bin/playly", *[p for p in state.get("pkgfiles", []) if p.endswith(".desktop")])
            if os.path.exists(f)]
    icons = [p for p in state.get("pkgfiles", []) if "/icons/" in p and os.path.isfile(p)]
    detail = {"rc": rc, "left": left, "iconsLeft": icons[:5]}
    if rc != 0 or left or icons:
        raise Fail({**detail, "out": tail(out)})
    return detail


def stop_wd():
    wd = state.pop("wd", None)
    if wd:
        wd.quit()
    if "td" in state:
        state["td"].terminate()
    kill_playly()


def main():
    log(f"distro={DISTRO} pkg={PKG} file={PKG_FILE}")
    _, osr = sh("cat /etc/os-release | grep PRETTY_NAME")
    log(osr.strip())
    start_env()
    seed_library()
    if not check("1-install", "install", c_install):
        save()
        return 1
    check("1-desktop", ".desktop + hicolor icons", c_desktop)
    check("1-ldd", "ldd: no missing libs", c_ldd)
    if check("2-launch", f"launch under Xvfb, alive {ALIVE_SEC}s, clean log", c_launch):
        check("3-window", "window created, size > 0", c_window)
        check("7-tray", "tray item via StatusNotifierWatcher", c_tray)
        check("2-single-instance", "second launch hands over and exits", c_single_instance)
        check("8-mpris-bus", "MPRIS name on the bus (normal launch)", c_mpris_presence)
    kill_playly()
    if check("4-webdriver", "WebKitWebDriver + tauri-driver session", c_webdriver_setup):
        check("4-ui-ipc", "UI rendered + IPC invoke", c_ui)
        if check("5-open-tracks", "tracks view lists seeded library", c_open_tracks):
            for fmt in FORMATS:
                check(f"5-audio-{fmt}", f"play {fmt}: position grows, sound in null sink", c_play, fmt)
        check("8-mpris", "MPRIS: playerctl title, play-pause, position", c_mpris)
        for lang in LANGS:
            check(f"6-lang-{lang}", f"language {lang}: dir, script, glyph not tofu", c_lang, lang)
        # Лог приложения под WebDriver тоже проверяем на ошибки (информативно: в нём и строки драйвера)
        bad, allowed = scan_log(os.path.join(R, "tauri-driver.log"))
        checks.append({"id": "2-log-webdriver", "name": "app log under WebDriver (info)", "status": "pass" if not bad else "fail",
                       "sec": 0, "detail": {"errorLines": bad[:30], "allowedNoise": allowed}})
    stop_wd()
    check("9-uninstall", "uninstall removes binary + .desktop", c_uninstall)
    state["settingsAtEnd"] = read_settings()
    save()
    fails = [c["id"] for c in checks if c["status"] == "fail"]
    log(f"DONE: {len(checks)} checks, fail: {fails}")
    return 1 if fails else 0


if __name__ == "__main__":
    try:
        code = main()
    except Exception:
        log("HARNESS CRASH\n" + traceback.format_exc())
        checks.append({"id": "harness", "name": "harness crashed", "status": "fail", "sec": 0,
                       "detail": traceback.format_exc()[-2000:]})
        save()
        code = 2
    finally:
        for k in ("td", "sni", "pulse", "xvfb"):
            if k in state:
                try:
                    state[k].terminate()
                except Exception:
                    pass
    sys.exit(code)

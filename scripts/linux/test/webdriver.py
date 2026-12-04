"""
Крошечный клиент W3C WebDriver на stdlib (urllib): ровно то, что нужно smoke-тесту Playly.
tauri-driver (порт 4444) передаёт команды WebKitWebDriver, тот управляет окном Playly.
"""
import json
import time
import urllib.error
import urllib.request

ELEMENT = "element-6066-11e4-a07c-4dcf9b9ce8ab"


class WDError(Exception):
    pass


class WebDriver:
    def __init__(self, base="http://127.0.0.1:4444"):
        self.base = base
        self.sid = None

    def req(self, method, path, body=None, timeout=60):
        data = json.dumps(body).encode() if body is not None else None
        r = urllib.request.Request(self.base + path, data=data, method=method,
                                   headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(r, timeout=timeout) as resp:
                return json.loads(resp.read() or b"{}").get("value")
        except urllib.error.HTTPError as e:
            text = e.read().decode("utf-8", "replace")
            try:
                v = json.loads(text)["value"]
                text = f'{v.get("error")}: {v.get("message")}'
            except Exception:
                pass
            raise WDError(f"{method} {path} -> HTTP {e.code}: {text[:500]}") from None

    def ready(self, timeout=30):
        """Ждём, пока tauri-driver начнёт принимать запросы"""
        end = time.time() + timeout
        while time.time() < end:
            try:
                self.req("GET", "/status", timeout=3)
                return True
            except Exception:
                time.sleep(0.5)
        return False

    def new_session(self, caps, timeout=120):
        v = self.req("POST", "/session", {"capabilities": {"alwaysMatch": caps}}, timeout=timeout)
        self.sid = v["sessionId"]
        return v

    def quit(self):
        if self.sid:
            try:
                self.req("DELETE", f"/session/{self.sid}", timeout=20)
            except Exception:
                pass
            self.sid = None

    def js(self, script, *args, timeout=60):
        return self.req("POST", f"/session/{self.sid}/execute/sync",
                        {"script": script, "args": list(args)}, timeout=timeout)

    def js_async(self, script, *args, timeout=60):
        """script получает аргументы и последним — колбэк done (arguments[arguments.length - 1])"""
        return self.req("POST", f"/session/{self.sid}/execute/async",
                        {"script": script, "args": list(args)}, timeout=timeout)

    def set_script_timeout(self, ms):
        self.req("POST", f"/session/{self.sid}/timeouts", {"script": ms})

    def click(self, element):
        """Настоящий клик WebDriver (жест пользователя: AudioContext разрешено запускать)"""
        if isinstance(element, dict):
            # W3C-ключ или старый "ELEMENT" — в зависимости от версии WebKitWebDriver
            eid = element.get(ELEMENT) or element.get("ELEMENT") or next(iter(element.values()))
        else:
            eid = element
        return self.req("POST", f"/session/{self.sid}/element/{eid}/click", {})

    def find(self, using, value):
        """Найти элемент (using: "css selector" или "xpath"); None, если нет"""
        try:
            return self.req("POST", f"/session/{self.sid}/element", {"using": using, "value": value})
        except WDError as e:
            if "no such element" in str(e):
                return None
            raise

    def title(self):
        return self.req("GET", f"/session/{self.sid}/title")

    def wait_js(self, script, *args, timeout=30, interval=0.5):
        """Повторяет script, пока он не вернёт истинное значение; возвращает его (или последнее ложное)"""
        end = time.time() + timeout
        last = None
        while True:
            try:
                last = self.js(script, *args)
            except WDError as e:
                last = None
                err = str(e)
                if time.time() >= end:
                    raise WDError(f"wait_js: {err}") from None
            if last:
                return last
            if time.time() >= end:
                return last
            time.sleep(interval)

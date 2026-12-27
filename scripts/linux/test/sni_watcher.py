#!/usr/bin/env python3
"""
Минимальный StatusNotifierWatcher (org.kde.StatusNotifierWatcher) на сессионной шине для smoke-теста трея.
Запускается до Playly: libayatana-appindicator видит наблюдателя и хост и регистрирует значок через него.
Каждая регистрация — строка JSON в файле (аргумент 1): кто зарегистрировался и свойства его значка.
"""
import json
import sys
import time

from gi.repository import Gio, GLib

OUT = sys.argv[1]
XML = """
<node>
  <interface name="org.kde.StatusNotifierWatcher">
    <method name="RegisterStatusNotifierItem"><arg type="s" direction="in"/></method>
    <method name="RegisterStatusNotifierHost"><arg type="s" direction="in"/></method>
    <property name="RegisteredStatusNotifierItems" type="as" access="read"/>
    <property name="IsStatusNotifierHostRegistered" type="b" access="read"/>
    <property name="ProtocolVersion" type="i" access="read"/>
    <signal name="StatusNotifierItemRegistered"><arg type="s"/></signal>
    <signal name="StatusNotifierItemUnregistered"><arg type="s"/></signal>
    <signal name="StatusNotifierHostRegistered"/>
  </interface>
</node>
"""
items = []


def write(entry):
    entry["time"] = time.time()
    with open(OUT, "a", encoding="utf-8") as f:
        f.write(json.dumps(entry, ensure_ascii=False) + "\n")


def item_props(conn, bus_name, path):
    """Свойства значка (Id, Title, Status, IconName) — чтобы видеть, что зарегистрировался именно Playly"""
    props = {}
    for name in ("Id", "Title", "Status", "IconName", "Category"):
        try:
            res = conn.call_sync(bus_name, path, "org.freedesktop.DBus.Properties", "Get",
                                 GLib.Variant("(ss)", ("org.kde.StatusNotifierItem", name)),
                                 GLib.VariantType("(v)"), Gio.DBusCallFlags.NONE, 3000, None)
            props[name] = res.unpack()[0]
        except GLib.Error as e:
            props[name] = "ERR " + e.message
    return props


def on_call(conn, sender, path, iface, method, params, invocation):
    if method == "RegisterStatusNotifierItem":
        arg = params.unpack()[0]
        # Параметр — путь объекта (на том же отправителе) или имя на шине
        bus_name, obj = (sender, arg) if arg.startswith("/") else (arg, "/StatusNotifierItem")
        key = bus_name + obj
        if key not in items:
            items.append(key)
        invocation.return_value(None)
        conn.emit_signal(None, "/StatusNotifierWatcher", "org.kde.StatusNotifierWatcher",
                         "StatusNotifierItemRegistered", GLib.Variant("(s)", (key,)))
        # Свойства читаем чуть позже: значок может ещё не опубликовать объект в момент регистрации
        GLib.timeout_add(500, lambda: write({"event": "item", "sender": sender, "arg": arg,
                                              "props": item_props(conn, bus_name, obj)}) and False)
    elif method == "RegisterStatusNotifierHost":
        invocation.return_value(None)
    else:
        invocation.return_dbus_error("org.freedesktop.DBus.Error.UnknownMethod", method)


def on_get(conn, sender, path, iface, prop):
    if prop == "RegisteredStatusNotifierItems":
        return GLib.Variant("as", items)
    if prop == "IsStatusNotifierHostRegistered":
        return GLib.Variant("b", True)
    if prop == "ProtocolVersion":
        return GLib.Variant("i", 0)
    return None


def on_bus(conn, name):
    info = Gio.DBusNodeInfo.new_for_xml(XML).interfaces[0]
    conn.register_object("/StatusNotifierWatcher", info, on_call, on_get, None)


def on_name(conn, name):
    write({"event": "watcher-ready", "name": name})


def on_lost(conn, name):
    write({"event": "watcher-lost", "name": name})
    sys.exit(1)


Gio.bus_own_name(Gio.BusType.SESSION, "org.kde.StatusNotifierWatcher", Gio.BusNameOwnerFlags.NONE,
                 on_bus, on_name, on_lost)
GLib.MainLoop().run()

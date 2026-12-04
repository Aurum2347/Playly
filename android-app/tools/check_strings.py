"""Checks the string resources of every UI language.

  python tools/check_strings.py            all languages
  python tools/check_strings.py de fr      only values-de, values-fr (folder suffix or language id)

For every values*/strings.xml: well-formed XML, the same keys as English (nothing missing, nothing extra),
the same format arguments (%1$s, %d, ...) as English in every string and plural form, the plural categories
the language needs, Android escaping (' and " inside text, leading @ ?), and strings left in English (WARN).
Also: every string the code uses exists in ru (default) and en.
Exit code 1 when there is an error.
"""
import os, re, subprocess, sys, xml.dom.minidom as m

root = "app/src/main"
res = root + "/res"

# Folder -> language for plural rules. Fun languages use the rules of their base language.
PLURALS = {
    "one few many other": "ru uk be pl cs sk lt",
    "one few other": "sr ro",
    "one many other": "fr es it pt",
    "zero one two few many other": "ar",
    "one two other": "iw he",
    "other": "ja zh ko vi th in id",
}
CATS = {lang: set(cats.split()) for cats, langs in PLURALS.items() for lang in langs.split()}
DEFAULT_CATS = {"one", "other"}
# Kept as is in every language.
SAME_OK = re.compile(r"^(Playly|%\d\$s|%\d\$d|%s|%d|[\d\s:.,%$sd()+−\-–/×•·]*|LRC|EQ|GIF|OK|FLAC|MP3|.*\.lrc|.*\.playly.*|"
                     r"LOLCAT.*|Bluetooth|USB|Wi-Fi|Android|Material You|HyperOS|MIUI|ReplayGain|Playly .*)$")

ARG = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfxXc%]")


def lang_of(folder):
    q = folder[len("values"):].lstrip("-")
    if not q:
        return "ru"
    if q.startswith("b+"):
        return q[2:].split("+")[0]
    return q.split("-")[0]


def text_of(node):
    return "".join(c.toxml() if c.nodeType == 1 else c.data for c in node.childNodes)


def load(folder):
    path = f"{res}/{folder}/strings.xml"
    raw = open(path, encoding="utf-8").read()
    doc = m.parseString(raw.encode("utf-8"))
    strings, plurals = {}, {}
    for e in doc.documentElement.childNodes:
        if e.nodeType != 1:
            continue
        name = e.getAttribute("name")
        if e.tagName == "string":
            if e.getAttribute("translatable") == "false":
                continue
            strings[name] = text_of(e)
        elif e.tagName == "plurals":
            plurals[name] = {i.getAttribute("quantity"): text_of(i) for i in e.getElementsByTagName("item")}
        else:
            raise ValueError(f"unexpected <{e.tagName}> {name}")
    return strings, plurals


def args(s):
    return sorted(a for a in ARG.findall(s) if a != "%%")


def escaping(s):
    """Android resource escaping problems in a raw value."""
    if len(s) >= 2 and s.startswith('"') and s.endswith('"'):
        return None
    if re.search(r"(?<!\\)'", s):
        return "unescaped '"
    if re.search(r'(?<!\\)"', s):
        return 'unescaped "'
    if s[:1] in "@?":
        return "leading " + s[0]
    return None


def check(folder, en_s, en_p, ru_s):
    errors, warns = [], []
    # Fun languages (private-use regions values-en-rQP …) must differ from their source (en or ru).
    variant = bool(re.match(r"values-(en|ru)-rQ[M-Z]$", folder)) and folder != "values-en-rQM"
    src = ru_s if lang_of(folder) == "ru" else en_s
    try:
        s, p = load(folder)
    except Exception as ex:  # noqa: BLE001
        return [f"XML: {ex}"], []
    lang = lang_of(folder)
    for k in sorted(set(en_s) - set(s)):
        errors.append(f"missing string {k}")
    for k in sorted(set(s) - set(en_s)):
        errors.append(f"extra string {k}")
    for k in sorted(set(en_p) - set(p)):
        errors.append(f"missing plurals {k}")
    for k in sorted(set(p) - set(en_p)):
        errors.append(f"extra plurals {k}")
    for k, v in s.items():
        if k not in en_s:
            continue
        if args(v) != args(en_s[k]):
            errors.append(f"{k}: args {args(v)} != {args(en_s[k])}")
        e = escaping(v)
        if e:
            errors.append(f"{k}: {e}")
        if not v.strip():
            errors.append(f"{k}: empty")
        if (variant and v == src.get(k)) and not SAME_OK.match(v):
            warns.append(k)
        elif not variant and lang not in ("en", "ru") and v == en_s[k] and not SAME_OK.match(v):
            warns.append(k)
    need = CATS.get(lang, DEFAULT_CATS)
    for k, forms in p.items():
        if k not in en_p:
            continue
        if set(forms) != need:
            errors.append(f"{k}: plural forms {sorted(forms)} != {sorted(need)}")
        want = args(en_p[k]["other"])
        for q, v in forms.items():
            got = args(v)
            # A form for exactly one item may say "one" instead of %d.
            if got != want and not (q in ("one", "zero", "two") and set(got) <= set(want)):
                errors.append(f"{k}[{q}]: args {got} != {want}")
            e = escaping(v)
            if e:
                errors.append(f"{k}[{q}]: {e}")
    return errors, warns


def used_names():
    out = subprocess.run(["grep", "-rhoE", r"R\.(string|plurals)\.[a-z_0-9]+", root + "/java"],
                         capture_output=True, text=True).stdout
    used = set(re.findall(r"R\.(?:string|plurals)\.([a-z_0-9]+)", out))
    out = subprocess.run(["grep", "-rhoE", r"@string/[a-z_0-9]+", res, root + "/AndroidManifest.xml"],
                         capture_output=True, text=True).stdout
    return used | set(re.findall(r"@string/([a-z_0-9]+)", out))


def main():
    os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    want = sys.argv[1:]
    folders = sorted(d for d in os.listdir(res) if d.startswith("values") and os.path.exists(f"{res}/{d}/strings.xml"))
    en_s, en_p = load("values-en")
    ru_s, ru_p = load("values")
    failed = False
    if not want:
        used = used_names()
        names = set(ru_s) | set(ru_p) | {"app_name"}
        missing = sorted(used - names)
        unused = sorted(names - used - {"app_name"})
        print(f"code: {len(used)} names used, missing in ru: {missing}, unused: {unused}")
        failed |= bool(missing)
    for folder in folders:
        if want and not any(folder == f"values-{w}" or folder == w or lang_of(folder) == w for w in want):
            continue
        errors, warns = check(folder, en_s, en_p, ru_s)
        status = "FAIL" if errors else "OK"
        print(f"{folder}: {status} ({len(errors)} errors, {len(warns)} same as source)")
        for e in errors[:40]:
            print("   ", e)
        if warns:
            print("    WARN same as source:", ", ".join(warns[:30]) + (" ..." if len(warns) > 30 else ""))
        failed |= bool(errors)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()

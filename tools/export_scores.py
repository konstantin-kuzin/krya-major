"""Export the embedded piano exercises as uncompressed MusicXML 4.0."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
src = (root / "app/src/main/java/ru/piano/check/Course.kt").read_text()
out = root / "scores"
out.mkdir(exist_ok=True)


def add(node, tag, value=None, **attrs):
    child = ET.SubElement(node, tag, attrs)
    if value is not None:
        child.text = str(value)
    return child


def export(idx, title, hand, variant, pattern):
    meter = 3 if idx in (16, 19) else 4
    units = 2 if idx in (9, 10) else 1
    tempo = 50 if idx in (9, 11, 12, 14, 17) or (idx == 20 and variant) else 60
    if idx <= 4:
        tempo = 50
    parts = [line.split() for line in pattern.split("/")]
    suffix = "base" if variant == 0 else "probe" if variant == 4 else f"reading-{variant}"
    path = out / f"{idx:02d}-{suffix}.musicxml"
    xml = ET.Element("score-partwise", version="4.0")
    add(add(xml, "work"), "work-title", title + (f" · С листа {variant}" if 0 < variant < 4 else ""))
    add(add(add(xml, "part-list"), "score-part", id="P1"), "part-name", "Фортепиано")
    part = add(xml, "part", id="P1")
    bars = len(parts[0])
    for b in range(bars):
        m = add(part, "measure", number=str(b+1))
        if b == 0:
            a = add(m, "attributes")
            add(a, "divisions", units)
            add(add(a, "key"), "fifths", 0)
            t = add(a, "time")
            add(t, "beats", meter)
            add(t, "beat-type", 4)
            add(a, "staves", len(parts))
            for i in range(len(parts)):
                bass = i == 1 or hand == "LEFT"
                c = add(a, "clef", number=str(i+1))
                add(c, "sign", "F" if bass else "G")
                add(c, "line", 4 if bass else 2)
            d = add(m, "direction", placement="above")
            mm = add(add(d, "direction-type"), "metronome")
            add(mm, "beat-unit", "quarter")
            add(mm, "per-minute", tempo)
            add(d, "sound", tempo=str(tempo))
        if idx == 19 and b in (0, bars//2):
            d = add(m, "direction", placement="below")
            add(add(add(d, "direction-type"), "dynamics"), "p" if b == 0 else "f")
            add(d, "staff", 1)
            add(d, "sound", dynamics="51" if b == 0 else "100")
        for i, line in enumerate(parts):
            if i:
                add(add(m, "backup"), "duration", meter*units)
            bar = line[b]
            pos = 0
            while pos < len(bar):
                symbol = bar[pos]
                rest = symbol == "."
                duration = units if rest else 1
                if rest and set(bar) == {"."}:
                    duration = len(bar)
                elif not rest:
                    while pos+duration < len(bar) and bar[pos+duration] == "-":
                        duration += 1
                for j, char in enumerate({"A":"13","B":"24","C":"35"}.get(symbol, symbol)):
                    n = add(m, "note")
                    if j:
                        add(n, "chord")
                    if rest:
                        add(n, "rest", measure="yes" if duration == len(bar) else "no")
                    else:
                        pitch = add(n, "pitch")
                        add(pitch, "step", "CDEFG"[int(char)-1])
                        add(pitch, "octave", 3 if i or hand == "LEFT" else 4)
                    add(n, "duration", duration)
                    add(n, "voice", i+1)
                    if not (rest and duration == len(bar)):
                        add(n, "type", {1:"eighth", 2:"quarter", 4:"half", 6:"half", 8:"whole"}[duration*2//units])
                        if duration == 3*units:
                            add(n, "dot")
                    add(n, "staff", i+1)
                    if duration < units:
                        add(n, "beam", "begin" if pos%2 == 0 else "end", number="1")
                    if not rest:
                        notation = add(n, "notations")
                        if idx == 18 and b == 0 and pos == 0:
                            add(notation, "slur", type="start", number="1")
                        if idx == 18 and b == 1 and pos+duration == len(bar):
                            add(notation, "slur", type="stop", number="1")
                        if idx == 18 and b >= 2:
                            add(add(notation, "articulations"), "staccato")
                        add(add(notation, "technical"), "fingering", 6-int(char) if i or hand == "LEFT" else int(char))
                pos += duration
        if b == bars-1:
            add(add(m, "barline", location="right"), "bar-style", "light-heavy")
    ET.indent(xml)
    ET.ElementTree(xml).write(path, encoding="utf-8", xml_declaration=True)
    parsed = ET.parse(path)
    for m in parsed.findall("./part/measure"):
        for i in range(len(parts)):
            total = sum(int(n.findtext("duration")) for n in m.findall("note")
                        if n.findtext("staff")==str(i+1) and n.find("chord") is None)
            assert total == meter*units, (path, total)
    return path


if __name__ == "__main__":
    files = set()
    for raw, title, hand, data in re.findall(r'Study\((\d+),"([^"]+)",Hand\.(\w+),.*?listOf\(([^)]*)\)', src, re.S):
        for v, pattern in enumerate(re.findall(r'"([^"]+)"', data)):
            files.add(export(int(raw), title, hand, 4 if title == "Проба Г" else v, pattern))
    assert len(files) == 81, len(files)
    print(f"{len(files)} scores exported and checked")
